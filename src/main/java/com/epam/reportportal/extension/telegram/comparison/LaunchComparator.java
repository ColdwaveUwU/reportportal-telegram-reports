package com.epam.reportportal.extension.telegram.comparison;

import com.epam.reportportal.extension.telegram.comparison.LaunchComparison.FailedTest;
import com.epam.ta.reportportal.entity.launch.Launch;
import java.sql.Savepoint;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import javax.sql.DataSource;
import org.apache.commons.lang3.StringUtils;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/**
 * Compares a launch with the previous finished one of the same project, name and chosen attributes. Tests are matched by
 * their unique id. An interrupted test counts as failed, as it does in the statistics of ReportPortal.
 */
public class LaunchComparator {

  private static final int QUERY_TIMEOUT_SECONDS = 30;

  private static final String KEYS = "unnest(ARRAY[:%s]::text[]) WITH ORDINALITY k(key, place)";

  private static final String VALUES = "ARRAY(SELECT a.value FROM item_attribute a "
      + "WHERE a.launch_id = %s.id AND a.key = k.key ORDER BY a.value)";

  private static final String HAS_SAME = String.format(VALUES, "l") + " = " + String.format(VALUES, "c");

  private static final String PREVIOUS_LAUNCH = "SELECT l.id FROM launch l JOIN launch c ON c.id = :launch "
      + "WHERE l.project_id = c.project_id AND l.name = c.name AND l.mode = 'DEFAULT' "
      + "AND l.status IN ('PASSED', 'FAILED') AND l.start_time < c.start_time "
      + "AND NOT EXISTS (SELECT 1 FROM " + String.format(KEYS, "required") + " WHERE NOT (" + HAS_SAME + ")) "
      + "ORDER BY ARRAY(SELECT " + HAS_SAME + " FROM " + String.format(KEYS, "preferred") + " ORDER BY k.place) DESC, "
      + "l.start_time DESC LIMIT 1";

  private static final String TEST = "test_item %1$s JOIN test_item_results %1$sr ON %1$sr.result_id = %1$s.item_id "
      + "AND COALESCE(%1$s.has_stats, TRUE) AND NOT COALESCE(%1$s.has_children, FALSE) ";

  private static final String FAILED_IN = "EXISTS (SELECT 1 FROM " + String.format(TEST, "f")
      + "WHERE f.unique_id = t.unique_id AND f.launch_id = %s AND fr.status IN ('FAILED', 'INTERRUPTED'))";

  private static final String NEW_FAILED = "SELECT t.name, t.path::text AS path FROM " + String.format(TEST, "t")
      + "WHERE t.launch_id = :launch AND tr.status IN ('FAILED', 'INTERRUPTED') "
      + "AND NOT " + String.format(FAILED_IN, ":previous") + " ORDER BY t.name, t.item_id";

  private static final String FIXED = "SELECT count(DISTINCT t.unique_id) FROM " + String.format(TEST, "t")
      + "WHERE t.launch_id = :launch AND tr.status = 'PASSED' "
      + "AND " + String.format(FAILED_IN, ":previous") + " AND NOT " + String.format(FAILED_IN, ":launch");

  private final NamedParameterJdbcTemplate database;
  private final Function<Long, Optional<Launch>> launches;

  public LaunchComparator(DataSource dataSource, Function<Long, Optional<Launch>> launches) {
    JdbcTemplate template = new JdbcTemplate(dataSource);
    template.setQueryTimeout(QUERY_TIMEOUT_SECONDS);
    this.database = new NamedParameterJdbcTemplate(template);
    this.launches = launches;
  }

  /**
   * A query that fails does not fail the transaction around: PostgreSQL would refuse everything after it.
   *
   * @param attributes the keys of the attributes the previous launch has the same values of; one with {@code ?} at the
   *                   end is preferred, not required, and of several ones the first is preferred most
   * @return the comparison, empty when the launch has nothing to be compared with
   */
  public Optional<LaunchComparison> compare(Long launchId, List<String> attributes) {
    return database.getJdbcOperations().execute((ConnectionCallback<Optional<LaunchComparison>>) connection -> {
      Savepoint beginning = connection.getAutoCommit() ? null : connection.setSavepoint();
      try {
        return find(launchId, attributes);
      } catch (RuntimeException e) {
        if (beginning != null) {
          connection.rollback(beginning);
        }
        throw e;
      }
    });
  }

  private Optional<LaunchComparison> find(Long launchId, List<String> attributes) {
    Map<String, Object> parameters = Map.of("launch", launchId, "required", getKeys(attributes, true), "preferred",
        getKeys(attributes, false));
    return database.queryForList(PREVIOUS_LAUNCH, parameters, Long.class).stream().findFirst().flatMap(launches)
        .map(previous -> compare(launchId, previous));
  }

  public static boolean isRequired(String attribute) {
    return !attribute.endsWith("?");
  }

  private LaunchComparison compare(Long launchId, Launch previous) {
    Map<String, Object> ids = Map.of("launch", launchId, "previous", previous.getId());
    List<FailedTest> newFailed = database.query(NEW_FAILED, ids,
        (row, index) -> new FailedTest(row.getString("name"), row.getString("path")));
    Integer fixed = database.queryForObject(FIXED, ids, Integer.class);
    return new LaunchComparison(previous, newFailed, fixed == null ? 0 : fixed);
  }

  private static List<String> getKeys(List<String> attributes, boolean areRequired) {
    return attributes.stream().filter(key -> isRequired(key) == areRequired).map(key -> StringUtils.removeEnd(key, "?"))
        .toList();
  }
}
