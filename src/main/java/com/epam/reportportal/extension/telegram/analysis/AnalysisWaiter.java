package com.epam.reportportal.extension.telegram.analysis;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/**
 * Runs an action when the auto-analysis of a launch is over. ReportPortal only queues the analysis before it tells the
 * plugins that a launch is finished, and never says when the results are in: they come in portions, and a test the
 * analyzer knows nothing of gets no answer. So the analysis is taken for finished when no test is left to investigate,
 * or when the defect marks of the launch have not changed for a while.
 */
public class AnalysisWaiter {

  private static final Logger LOGGER = LoggerFactory.getLogger(AnalysisWaiter.class);

  private static final String MARKS = "SELECT count(*) FILTER (WHERE g.issue_group = 'TO_INVESTIGATE' "
      + "AND NOT COALESCE(i.ignore_analyzer, FALSE)) AS waiting, "
      + "COALESCE(md5(string_agg(i.issue_id || ':' || i.issue_type || ':' || COALESCE(i.auto_analyzed, FALSE), ',' "
      + "ORDER BY i.issue_id)), '') AS marks FROM test_item t JOIN issue i ON i.issue_id = t.item_id "
      + "JOIN issue_type y ON y.id = i.issue_type JOIN issue_group g ON g.issue_group_id = y.issue_group_id "
      + "WHERE t.launch_id = :launch";

  private final NamedParameterJdbcTemplate database;
  private final ScheduledExecutorService executor;
  private final Duration poll;

  /**
   * How long the analysis is waited for.
   *
   * @param quiet how long the marks stay the same when the analysis is over; zero is not to wait
   * @param limit how long to wait at most
   */
  public record Waiting(Duration quiet, Duration limit) {

  }

  public AnalysisWaiter(DataSource dataSource, ScheduledExecutorService executor, Duration poll) {
    this.database = new NamedParameterJdbcTemplate(dataSource);
    this.executor = executor;
    this.poll = poll;
  }

  public void runAfterAnalysis(Long launchId, Waiting waiting, Runnable action) {
    long now = System.nanoTime();
    executor.execute(() -> check(launchId, waiting, action, now, now, null));
  }

  private void check(Long launchId, Waiting waiting, Runnable action, long started, long changed, String knownMarks) {
    long now = System.nanoTime();
    try {
      Marks marks = database.queryForObject(MARKS, Map.of("launch", launchId),
          (row, index) -> new Marks(row.getInt("waiting"), row.getString("marks")));
      long lastChange = marks.value().equals(knownMarks) ? changed : now;
      boolean analyzed = marks.waiting() == 0 || now - lastChange >= waiting.quiet().toNanos();
      if (!analyzed && now - started < waiting.limit().toNanos()) {
        executor.schedule(() -> check(launchId, waiting, action, started, lastChange, marks.value()),
            poll.toMillis(), TimeUnit.MILLISECONDS);
        return;
      }
    } catch (RuntimeException e) {
      LOGGER.warn("The analysis of launch {} is not waited for", launchId, e);
    }
    action.run();
  }

  /**
   * @param waiting how many tests are still to be investigated
   * @param value   changes with any mark of the launch
   */
  private record Marks(int waiting, String value) {

  }
}
