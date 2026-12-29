package com.epam.reportportal.extension.telegram.analysis;

import com.epam.reportportal.extension.telegram.analysis.AnalysisMarks.Marks;
import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Waits until the auto-analysis of a launch is over, then runs actions.
 *
 * <p>ReportPortal only queues the analysis before it tells the plugins that a launch has finished. It never tells when the
 * results are ready. The results come in portions, and the analyzer gives no answer for a test it cannot match.
 *
 * <p>So the plugin decides itself. The analysis is over when no test is left to investigate, or when the defect marks have
 * not changed for a while. When the marks cannot be read, the wait ends only at its limit.
 */
public class AnalysisWaiter {

  private static final Logger LOGGER = LoggerFactory.getLogger(AnalysisWaiter.class);

  private final AnalysisMarks analysisMarks;
  private final ScheduledExecutorService executor;
  private final Duration poll;
  private final LongSupplier time;
  private final StoppedLaunches stopped;
  /**
   * The checks that are still waiting, by launch id.
   */
  private final Map<Long, Set<Check>> checks = new HashMap<>();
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
   * Replaces everything that still waits for the same launch: after a rerun the launch finishes again.
   *
   * @param actions each one runs once, after its own wait
   */
  public synchronized void runAfterAnalysis(Long launchId, Map<Waiting, Runnable> actions) {
    checks.remove(launchId);
    if (closed) {
      stopped.name(launchId);
    } else if (!actions.isEmpty()) {
      long now = time.getAsLong();
      AtomicBoolean isWarned = new AtomicBoolean();
      Set<Check> started = new HashSet<>();
      actions.forEach((waiting, action) -> started.add(new Check(launchId, waiting, action, now, isWarned)));
      checks.put(launchId, started);
      started.forEach(executor::execute);
    }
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
    return checks.getOrDefault(check.launchId, Set.of()).contains(check);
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

  /**
   * One wait of one launch. It looks at the marks again and again until the analysis is over.
   */
  private class Check implements Runnable {

    private final Long launchId;
    private final Waiting waiting;
    private final Runnable action;
    private final long started;
    private final QuietTime quietTime;
    /**
     * Shared by all the waits of a launch, so the log has one warning.
     */
    private final AtomicBoolean isWarned;

    private Check(Long launchId, Waiting waiting, Runnable action, long started, AtomicBoolean isWarned) {
      this.launchId = launchId;
      this.waiting = waiting;
      this.action = action;
      this.started = started;
      this.quietTime = new QuietTime(started);
      this.isWarned = isWarned;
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
      long now = time.getAsLong();
      return isAnalyzed(now) || Duration.ofNanos(now - started).compareTo(waiting.limit()) >= 0;
    }

    /**
     * Catches any error. The executor would swallow it, the wait would stop, and the message would be lost.
     */
    private boolean isAnalyzed(long now) {
      try {
        Marks marks = analysisMarks.read(launchId);
        return quietTime.add(marks.digest(), now).compareTo(waiting.quiet()) >= 0 || marks.toInvestigate() == 0;
      } catch (RuntimeException | Error e) {
        quietTime.leaveOut(now);
        warnOnce(e);
        return false;
      }
    }

    private void warnOnce(Throwable error) {
      if (isWaitedFor(this) && !isWarned.getAndSet(true)) {
        LOGGER.warn("The analysis of launch {} cannot be seen now, it is looked at again every {} s", launchId,
            poll.toSeconds(), error);
      }
    }
  }
}
