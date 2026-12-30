package com.epam.reportportal.extension.telegram.analysis;

import com.epam.reportportal.extension.telegram.analysis.AnalysisMarks.Marks;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Waits until the auto-analysis of a launch is over, then runs an action.
 *
 * <p>ReportPortal only queues the analysis before it tells the plugins that a launch has finished. It never tells when the
 * results are ready. The results come in portions, and the analyzer gives no answer for a test it cannot match.
 *
 * <p>So the plugin decides itself. The analysis is over when no test is left to investigate, or when the defect marks have
 * not changed for a while. When the marks cannot be read, the wait ends only at its limit.
 */
public class AnalysisWaiter {

  private static final Logger LOGGER = LoggerFactory.getLogger(AnalysisWaiter.class);
  private static final Duration QUIET = Duration.ofMinutes(3);
  private static final Duration LIMIT = Duration.ofMinutes(30);

  private final AnalysisMarks analysisMarks;
  private final ScheduledExecutorService executor;
  private final Duration poll;
  private final LongSupplier time;
  private final StoppedLaunches stopped;
  /**
   * The checks that are still waiting, by launch id.
   */
  private final Map<Long, Check> checks = new HashMap<>();
  private boolean closed;

  /**
   * @param time gives nanoseconds, like {@link System#nanoTime()}
   */
  public AnalysisWaiter(AnalysisMarks analysisMarks, ScheduledExecutorService executor, Duration poll, LongSupplier time,
      StoppedLaunches stopped) {
    this.analysisMarks = analysisMarks;
    this.executor = executor;
    this.poll = poll;
    this.time = time;
    this.stopped = stopped;
  }

  /**
   * Replaces the action that still waits for the same launch: after a rerun the launch finishes again.
   *
   * @param action runs once
   */
  public synchronized void runAfterAnalysis(Long launchId, Runnable action) {
    if (closed) {
      stopped.name(launchId);
      return;
    }
    Check check = new Check(launchId, action, time.getAsLong());
    checks.put(launchId, check);
    executor.execute(check);
  }

  /**
   * Gives up the action that still waits for the launch, if there is one.
   */
  public synchronized void forget(Long launchId) {
    checks.remove(launchId);
  }

  /**
   * Gives up all the waits and names their launches in the log.
   */
  public synchronized void close() {
    closed = true;
    checks.keySet().forEach(stopped::name);
    checks.clear();
  }

  private synchronized boolean isWaitedFor(Check check) {
    return checks.get(check.launchId) == check;
  }

  private synchronized void checkLater(Check check) {
    if (isWaitedFor(check)) {
      executor.schedule(check, poll.toMillis(), TimeUnit.MILLISECONDS);
    }
  }

  /**
   * @return whether the action of the check still has to run
   */
  private synchronized boolean finish(Check check) {
    return checks.remove(check.launchId, check);
  }

  /**
   * The wait of one launch. It looks at the marks again and again until the analysis is over.
   */
  private class Check implements Runnable {

    private final Long launchId;
    private final Runnable action;
    private final long started;
    private final QuietTime quietTime;
    private boolean isWarned;

    private Check(Long launchId, Runnable action, long started) {
      this.launchId = launchId;
      this.action = action;
      this.started = started;
      this.quietTime = new QuietTime(started);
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
      long now = time.getAsLong();
      return isAnalyzed(now) || Duration.ofNanos(now - started).compareTo(LIMIT) >= 0;
    }

    /**
     * Catches any error. The executor would swallow it, the wait would stop, and the message would be lost.
     */
    private boolean isAnalyzed(long now) {
      try {
        Marks marks = analysisMarks.read(launchId);
        return quietTime.add(marks.digest(), now).compareTo(QUIET) >= 0 || marks.toInvestigate() == 0;
      } catch (RuntimeException | Error e) {
        quietTime.leaveOut(now);
        warnOnce(e);
        return false;
      }
    }

    private void warnOnce(Throwable error) {
      if (isWaitedFor(this) && !isWarned) {
        LOGGER.warn("The analysis of launch {} cannot be seen now, it is looked at again every {} s", launchId,
            poll.toSeconds(), error);
        isWarned = true;
      }
    }
  }
}
