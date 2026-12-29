package com.epam.reportportal.extension.telegram.analysis;

import java.util.Map;
import javax.sql.DataSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/**
 * Reads the defect marks of the failed tests of a launch from the database.
 */
public class AnalysisMarks {

  private static final String QUERY = "SELECT count(*) FILTER (WHERE g.issue_group = 'TO_INVESTIGATE' "
      + "AND NOT COALESCE(i.ignore_analyzer, FALSE)) AS waiting, "
      + "COALESCE(md5(string_agg(i.issue_id || ':' || i.issue_type || ':' || COALESCE(i.auto_analyzed, FALSE), ',' "
      + "ORDER BY i.issue_id)), '') AS marks FROM test_item t JOIN issue i ON i.issue_id = t.item_id "
      + "JOIN issue_type y ON y.id = i.issue_type JOIN issue_group g ON g.issue_group_id = y.issue_group_id "
      + "WHERE t.launch_id = :launch";

  private final NamedParameterJdbcTemplate database;

  /**
   * @param toInvestigate the number of tests the analyzer may still mark
   * @param digest        changes when any mark of the launch changes
   */
  record Marks(int toInvestigate, String digest) {

  }

  public AnalysisMarks(DataSource dataSource) {
    database = new NamedParameterJdbcTemplate(dataSource);
  }

  Marks read(Long launchId) {
    return database.queryForObject(QUERY, Map.of("launch", launchId),
        (row, index) -> new Marks(row.getInt("waiting"), row.getString("marks")));
  }
}
