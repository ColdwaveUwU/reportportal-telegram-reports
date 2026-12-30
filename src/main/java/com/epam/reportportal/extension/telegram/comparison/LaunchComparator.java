package com.epam.reportportal.extension.telegram.comparison;

import com.epam.reportportal.extension.telegram.comparison.LaunchComparison.FailedTest;
import com.epam.reportportal.extension.telegram.utils.Savepoints;
import com.epam.ta.reportportal.entity.launch.Launch;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import javax.sql.DataSource;
import org.apache.commons.lang3.StringUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/**
 * Compares a launch with the previous finished launch of the same project, name and chosen attributes.
 *
 * <p>Tests are matched by their unique id. A test repeated in a launch counts once. An interrupted test counts as failed, as
 * in the statistics of ReportPortal.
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

  /**
   * For a repeated test the query takes the last failure. The unique id may be empty: such tests are all different.
   */
  private static final String NEW_FAILED = "SELECT name, path::text AS path FROM (SELECT DISTINCT ON (t.unique_id, single) "
      + "CASE WHEN t.unique_id IS NULL THEN t.item_id END AS single, t.item_id, t.name, t.path FROM "
      + String.format(TEST, "t")
      + "WHERE t.launch_id = :launch AND tr.status IN ('FAILED', 'INTERRUPTED') "
      + "AND NOT " + String.format(FAILED_IN, ":previous") + " ORDER BY t.unique_id, single, t.item_id DESC) failed "
      + "ORDER BY name, item_id";

  private static final String FIXED = "SELECT count(DISTINCT t.unique_id) FROM " + String.format(TEST, "t")
      + "WHERE t.launch_id = :launch AND tr.status = 'PASSED' "
      + "AND " + String.format(FAILED_IN, ":previous") + " AND NOT " + String.format(FAILED_IN, ":launch");

  private final NamedParameterJdbcTemplate database;
  private final Function<Long, Optional<Launch>> launches;

  public LaunchComparator(DataSource dataSource, Function<Long, Optional<Launch>> launches) {
    this(dataSource, launches, QUERY_TIMEOUT_SECONDS);
  }

  LaunchComparator(DataSource dataSource, Function<Long, Optional<Launch>> launches, int timeoutSeconds) {
    JdbcTemplate template = new JdbcTemplate(dataSource);
    template.setQueryTimeout(timeoutSeconds);
    this.database = new NamedParameterJdbcTemplate(template);
    this.launches = launches;
  }

  /**
   * An error of a query does not spoil the outer transaction: PostgreSQL would refuse every later query in it.
   *
   * @param attributes the keys of the attributes that must have the same values in both launches. A key with {@code ?} at
   *                   the end is only preferred, and an earlier key is preferred more
   * @return the comparison, empty when there is no previous launch
   */
  public Optional<LaunchComparison> compare(Long launchId, List<String> attributes) {
    return Savepoints.run(database.getJdbcOperations(), () -> find(launchId, attributes));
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
