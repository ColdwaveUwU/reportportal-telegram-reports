package com.epam.reportportal.extension.telegram.analysis;

import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/**
 * Runs actions when the auto-analysis of a launch is over. ReportPortal only queues the analysis before it tells the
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
  private final LongSupplier time;
  /**
   * What is waited for now, by the launches.
   */
  private final Map<Long, Set<Check>> checks = new HashMap<>();
  private boolean closed;

  /**
   * How long the analysis is waited for.
   *
   * @param quiet how long the marks stay the same when the analysis is over; zero is not to wait
   * @param limit how long to wait at most
   */
  public record Waiting(Duration quiet, Duration limit) {

  }

  /**
   * @param time nanoseconds, as those of {@link System#nanoTime()}
   */
  public AnalysisWaiter(DataSource dataSource, ScheduledExecutorService executor, Duration poll, LongSupplier time) {
    this.database = new NamedParameterJdbcTemplate(dataSource);
    this.executor = executor;
    this.poll = poll;
    this.time = time;
  }

  /**
   * Takes the place of all that still waits for the same launch: it is finished anew, after a rerun.
   *
   * @param actions each is run once, after its own wait
   */
  public synchronized void runAfterAnalysis(Long launchId, Map<Waiting, Runnable> actions) {
    checks.remove(launchId);
    if (closed) {
      logStopped(launchId);
    } else if (!actions.isEmpty()) {
      long now = time.getAsLong();
      Set<Check> started = new HashSet<>();
      actions.forEach((waiting, action) -> started.add(new Check(launchId, waiting, action, now)));
      checks.put(launchId, started);
      started.forEach(executor::execute);
    }
  }

  /**
   * Gives up all that is waited for.
   */
  public synchronized void close() {
    closed = true;
    checks.keySet().forEach(AnalysisWaiter::logStopped);
    checks.clear();
  }

  private synchronized boolean isWaitedFor(Check check) {
    return checks.getOrDefault(check.launchId, Set.of()).contains(check);
  }

  private synchronized void checkLater(Check check) {
    if (isWaitedFor(check)) {
      executor.schedule(check, poll.toMillis(), TimeUnit.MILLISECONDS);
    }
  }

  /**
   * @return whether the action of the check is still to be run
   */
  private synchronized boolean finish(Check check) {
    if (!isWaitedFor(check)) {
      return false;
    }
    Set<Check> ofLaunch = checks.get(check.launchId);
    ofLaunch.remove(check);
    if (ofLaunch.isEmpty()) {
      checks.remove(check.launchId);
    }
    return true;
  }

  private static void logStopped(Long launchId) {
    LOGGER.error("The messages of launch {} are not sent: the plugin is stopped", launchId);
  }

  /**
   * One wait of a launch. It looks at the marks, then again after a while, until the analysis is over.
   */
  private class Check implements Runnable {

    private final Long launchId;
    private final Waiting waiting;
    private final Runnable action;
    private final long started;
    private long changed;
    private String knownMarks;

    private Check(Long launchId, Waiting waiting, Runnable action, long started) {
      this.launchId = launchId;
      this.waiting = waiting;
      this.action = action;
      this.started = started;
      this.changed = started;
    }

    @Override
    public void run() {
      if (isWaitedFor(this) && !isOver()) {
        checkLater(this);
      } else if (finish(this)) {
        action.run();
      }
    }

    private boolean isOver() {
      if (waiting.quiet().isZero()) {
        return true;
      }
      try {
        long now = time.getAsLong();
        Marks marks = database.queryForObject(MARKS, Map.of("launch", launchId),
            (row, index) -> new Marks(row.getInt("waiting"), row.getString("marks")));
        if (!marks.value().equals(knownMarks)) {
          knownMarks = marks.value();
          changed = now;
        }
        return marks.waiting() == 0 || now - changed >= waiting.quiet().toNanos()
            || now - started >= waiting.limit().toNanos();
      } catch (RuntimeException e) {
        if (isWaitedFor(this)) {
          LOGGER.warn("The analysis of launch {} is not waited for", launchId, e);
        }
        return true;
      }
    }
  }

  /**
   * @param waiting how many tests are still to be investigated
   * @param value   changes with any mark of the launch
   */
  private record Marks(int waiting, String value) {

  }
}
