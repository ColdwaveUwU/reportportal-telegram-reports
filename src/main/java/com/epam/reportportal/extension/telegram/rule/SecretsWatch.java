package com.epam.reportportal.extension.telegram.rule;

import java.time.Duration;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Encrypts the saved rules again and again. Once is not enough. The API saves a rule as it is. ReportPortal also writes all
 * the rules of a project back after a request that has read them, and this may restore plain values.
 */
public class SecretsWatch {

  private static final Logger LOGGER = LoggerFactory.getLogger(SecretsWatch.class);

  private final SavedSecrets savedSecrets;
  private boolean isFailing;
  private volatile boolean isStopped;

  public SecretsWatch(SavedSecrets savedSecrets) {
    this.savedSecrets = savedSecrets;
  }

  /**
   * @param executor runs the work in its own threads. ReportPortal loads a plugin inside a transaction, and an error of the
   *                 database would spoil it
   */
  public void start(ScheduledExecutorService executor, Duration period) {
    executor.scheduleWithFixedDelay(this::encrypt, 0, period.toMillis(), TimeUnit.MILLISECONDS);
  }

  /**
   * Call it before the thread pool stops. An error in an interrupted round is not a failure and is not logged after this.
   */
  public void stop() {
    isStopped = true;
  }

  /**
   * Catches any error, because the executor would silently stop all the next rounds. The log has one line for a series of
   * failures: rules with plain values still work.
   */
  private void encrypt() {
    try {
      int encrypted = savedSecrets.encrypt();
      if (encrypted > 0) {
        LOGGER.info("Bot tokens and chats of the rules that were plain text are encrypted: {}", encrypted);
      }
      isFailing = false;
    } catch (RuntimeException | Error e) {
      if (!isFailing && !isStopped) {
        LOGGER.error("The bot tokens and the chats of the rules are not encrypted", e);
      }
      isFailing = true;
    }
  }
}
