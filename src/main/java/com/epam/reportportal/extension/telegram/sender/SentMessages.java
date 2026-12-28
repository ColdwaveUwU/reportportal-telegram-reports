package com.epam.reportportal.extension.telegram.sender;

import com.epam.reportportal.extension.telegram.rule.RuleSettings;
import com.epam.reportportal.extension.telegram.utils.MemoizingSupplier;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Remembers which message of a chat tells of a launch by a rule, so that it can be replied to. ReportPortal has no place
 * for that, so there is a small table for it in the same database, made when the first such message is sent.
 */
public class SentMessages {

  private static final Logger LOGGER = LoggerFactory.getLogger(SentMessages.class);

  /**
   * One server makes the table while the others wait. It refers to no table of ReportPortal: that would hold up the launches
   * now, and the changes ReportPortal makes to its tables later.
   */
  private static final String PREPARE = """
      DO $$
      BEGIN
          IF to_regclass('telegram_message') IS NULL THEN
              PERFORM pg_advisory_xact_lock(hashtext('telegram_message'));
              CREATE TABLE IF NOT EXISTS telegram_message (
                  launch_id BIGINT NOT NULL,
                  rule_id BIGINT NOT NULL,
                  chat VARCHAR NOT NULL,
                  message_id BIGINT NOT NULL,
                  sent_at TIMESTAMP NOT NULL DEFAULT now(),
                  PRIMARY KEY (launch_id, rule_id)
              );
          END IF;
      END
      $$""";
  private static final String REMEMBER = "INSERT INTO telegram_message (launch_id, rule_id, chat, message_id) "
      + "VALUES (:launch, :rule, :chat, :message) ON CONFLICT (launch_id, rule_id) DO UPDATE "
      + "SET chat = EXCLUDED.chat, message_id = EXCLUDED.message_id, sent_at = now()";
  /**
   * Launches are deleted, and the messages about them go only by their age.
   */
  private static final String IS_OLD = "sent_at < now() - INTERVAL '90 days'";
  private static final String FORGET = "DELETE FROM telegram_message WHERE " + IS_OLD;
  private static final String FIND = "SELECT message_id FROM telegram_message "
      + "WHERE launch_id = :launch AND rule_id = :rule AND chat = :chat AND NOT " + IS_OLD;

  private final Supplier<NamedParameterJdbcTemplate> database;
  private final TransactionOperations transaction;

  /**
   * @param transaction one of its own: an error in it must not spoil the one ReportPortal runs a command in
   */
  public SentMessages(DataSource dataSource, TransactionOperations transaction) {
    this.transaction = transaction;
    database = new MemoizingSupplier<>(() -> {
      NamedParameterJdbcTemplate prepared = new NamedParameterJdbcTemplate(dataSource);
      transaction.executeWithoutResult(status -> prepared.getJdbcOperations().execute(PREPARE));
      return prepared;
    });
  }

  /**
   * The message is in the chat already, so an error is no more than a line in the log.
   *
   * @param id of the message in its chat
   */
  public void remember(TelegramMessage message, long id) {
    try {
      NamedParameterJdbcTemplate prepared = database.get();
      transaction.executeWithoutResult(status -> {
        prepared.update(REMEMBER, Map.of("launch", message.launchId(), "rule", message.ruleId(), "chat",
            getChat(message.settings()), "message", id));
        prepared.getJdbcOperations().update(FORGET);
      });
    } catch (RuntimeException e) {
      LOGGER.warn("The message of {} is sent, but cannot be replied to later", message, e);
    }
  }

  /**
   * @return the id of the last message the rule has sent about the launch to the chat it has now
   */
  public Optional<Long> find(TelegramMessage message) {
    try {
      NamedParameterJdbcTemplate prepared = database.get();
      return transaction.execute(status -> prepared.queryForList(FIND, Map.of("launch", message.launchId(), "rule",
          message.ruleId(), "chat", getChat(message.settings())), Long.class).stream().findFirst());
    } catch (RuntimeException e) {
      LOGGER.warn("The message of {} to reply to is not found", message, e);
      return Optional.empty();
    }
  }

  /**
   * The id of a message is good for one chat and one bot, which stays the same with a new token. Neither is kept as it is.
   */
  private static String getChat(RuleSettings settings) {
    return DigestUtils.sha256Hex(StringUtils.substringBefore(settings.apiKey(), ":") + " " + settings.chatId());
  }
}
