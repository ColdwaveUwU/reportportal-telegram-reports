package com.epam.reportportal.extension.telegram.event.launch;

import com.epam.reportportal.extension.telegram.event.launch.ReportJournal.MissedLaunch;
import java.time.Duration;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Looks for finished launches that nobody reports, again and again, see {@link ReportJournal}.
 */
public class LaunchWatch {

  private static final Logger LOGGER = LoggerFactory.getLogger(LaunchWatch.class);

  private final ReportJournal journal;
  private final Consumer<MissedLaunch> listener;
  private boolean isFailing;
  private volatile boolean isStopped;

  public LaunchWatch(ReportJournal journal, TelegramLaunchFinishEventListener listener) {
    this.journal = journal;
    this.listener = listener::report;
  }

  public void start(ScheduledExecutorService executor, Duration period) {
    executor.scheduleWithFixedDelay(this::look, 0, period.toMillis(), TimeUnit.MILLISECONDS);
  }

  /**
   * Call it before the thread pool stops. An error in an interrupted round is not a failure and is not logged after this.
   */
  public void stop() {
    isStopped = true;
  }

  /**
   * Catches any error, because the executor would silently stop all the next rounds. The log has one line for a series of
   * failures.
   */
  private void look() {
    try {
      if (!isStopped) {
        journal.look().forEach(listener);
      }
      isFailing = false;
    } catch (RuntimeException | Error e) {
      if (!isFailing && !isStopped) {
        LOGGER.error("Finished launches are not looked for", e);
      }
      isFailing = true;
    }
  }
}
