package com.epam.reportportal.extension.telegram.comparison;

import com.epam.reportportal.extension.telegram.comparison.LaunchComparison.FailedTest;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/**
 * Compares a launch with the previous finished one of the same project, name, platform and provider; one of the same
 * version is preferred. Tests are matched by their unique id. An interrupted test counts as failed, as it does in the
 * statistics of ReportPortal.
 */
public class LaunchComparator {

  /**
   * The attributes the previous launch has the same values of.
   */
  public static final List<String> MATCHED_ATTRIBUTES = List.of("platform", "provider");

  private static final int QUERY_TIMEOUT_SECONDS = 30;

  private static final String ATTRIBUTE = "COALESCE((SELECT string_agg(a.value, ',' ORDER BY a.value) "
      + "FROM item_attribute a WHERE a.launch_id = %s.id AND a.key = '%s'), '')";

  private static final String PREVIOUS_LAUNCH = "SELECT l.id, l.number FROM launch l JOIN launch c ON c.id = :launch "
      + "WHERE l.project_id = c.project_id AND l.name = c.name AND l.mode = 'DEFAULT' "
      + "AND l.status IN ('PASSED', 'FAILED') AND l.start_time < c.start_time "
      + "AND " + MATCHED_ATTRIBUTES.stream().map(LaunchComparator::sameAttribute).collect(Collectors.joining(" AND "))
      + " ORDER BY (" + sameAttribute("version") + ") DESC, l.start_time DESC LIMIT 1";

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

  public LaunchComparator(DataSource dataSource) {
    JdbcTemplate template = new JdbcTemplate(dataSource);
    template.setQueryTimeout(QUERY_TIMEOUT_SECONDS);
    this.database = new NamedParameterJdbcTemplate(template);
  }

  /**
   * @return the comparison, empty when the launch has nothing to be compared with
   */
  public Optional<LaunchComparison> compare(Long launchId) {
    return database.query(PREVIOUS_LAUNCH, Map.of("launch", launchId),
            (row, index) -> new long[]{row.getLong("id"), row.getLong("number")})
        .stream().findFirst().map(previous -> compare(launchId, previous[0], previous[1]));
  }

  private LaunchComparison compare(Long launchId, long previousId, long previousNumber) {
    Map<String, Object> launches = Map.of("launch", launchId, "previous", previousId);
    List<FailedTest> newFailed = database.query(NEW_FAILED, launches,
        (row, index) -> new FailedTest(row.getString("name"), row.getString("path")));
    Integer fixed = database.queryForObject(FIXED, launches, Integer.class);
    return new LaunchComparison(previousId, previousNumber, newFailed, fixed == null ? 0 : fixed);
  }

  private static String sameAttribute(String key) {
    return String.format(ATTRIBUTE, "l", key) + " = " + String.format(ATTRIBUTE, "c", key);
  }
}
