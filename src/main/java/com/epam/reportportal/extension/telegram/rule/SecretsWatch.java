package com.epam.reportportal.extension.telegram.rule;

import java.time.Duration;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Keeps the bot tokens and the chats of the saved rules encrypted. Once is not enough: a request of ReportPortal that has
 * read a project writes all its rules back at the end, as they were, and the API saves a rule as it comes.
 */
public class SecretsWatch {

  private static final Logger LOGGER = LoggerFactory.getLogger(SecretsWatch.class);

  private final Supplier<RuleSecrets> secrets;
  private final DataSource dataSource;
  private boolean isFailing;

  public SecretsWatch(Supplier<RuleSecrets> secrets, DataSource dataSource) {
    this.secrets = secrets;
    this.dataSource = dataSource;
  }

  /**
   * @param executor the threads to work in: ReportPortal loads a plugin in a transaction of its own, which an error of the
   *                 database would break
   */
  public void start(ScheduledExecutorService executor, Duration period) {
    executor.scheduleWithFixedDelay(this::hide, 0, period.toMillis(), TimeUnit.MILLISECONDS);
  }

  /**
   * The rules send as well when they stay as they are, so a failure is only named in the log, and not every time again. Any
   * failure is caught here: one that gets to the executor ends all the next rounds in silence.
   */
  private void hide() {
    try {
      int hidden = secrets.get().hideInSavedRules(dataSource);
      if (hidden > 0) {
        LOGGER.info("Bot tokens and chats of the rules that were plain text are encrypted: {}", hidden);
      }
      isFailing = false;
    } catch (RuntimeException | Error e) {
      if (!isFailing) {
        LOGGER.error("The bot tokens and the chats of the rules are not encrypted", e);
      }
      isFailing = true;
    }
  }
}
