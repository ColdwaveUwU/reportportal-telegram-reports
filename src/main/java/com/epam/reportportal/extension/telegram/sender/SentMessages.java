package com.epam.reportportal.extension.telegram.sender;

import com.epam.reportportal.extension.telegram.rule.RuleSettings.Address;
import java.util.Map;
import java.util.Optional;
import javax.sql.DataSource;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Stores the ids of the sent messages, so that a reply can find its message later. ReportPortal has no place for them, so
 * the plugin has a small table in the same database. The table is created when the first message that may get a reply is
 * sent.
 *
 * <p>A command stores the ids in the transaction of ReportPortal, so other transactions see them only after the command
 * ends. A reply sent before that comes as an ordinary message. A command that fails stores nothing, because ReportPortal
 * rolls the transaction back.
 */
public class SentMessages {

  private static final Logger LOGGER = LoggerFactory.getLogger(SentMessages.class);

  /**
   * The lock lets one server create the table while the others wait. The table has no foreign keys to the tables of
   * ReportPortal. They would lock these tables now and get in the way of the migrations of ReportPortal later.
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
  /**
   * A command stores its ids at the end. By then the queue may have stored a later message of the same chat, so an id may
   * only grow within one chat.
   */
  private static final String REMEMBER = "INSERT INTO telegram_message (launch_id, rule_id, chat, message_id) "
      + "VALUES (:launch, :rule, :chat, :message) ON CONFLICT (launch_id, rule_id) DO UPDATE "
      + "SET chat = EXCLUDED.chat, message_id = EXCLUDED.message_id, sent_at = now() "
      + "WHERE telegram_message.chat <> EXCLUDED.chat OR telegram_message.message_id < EXCLUDED.message_id";
  /**
   * Messages of deleted launches are not removed at once. They are removed when they are 90 days old.
   */
  private static final String IS_OLD = "sent_at < now() - INTERVAL '90 days'";
  /**
   * Skips the rows that another transaction is deleting now.
   */
  private static final String FORGET = "DELETE FROM telegram_message WHERE (launch_id, rule_id) IN (SELECT launch_id, "
      + "rule_id FROM telegram_message WHERE " + IS_OLD + " FOR UPDATE SKIP LOCKED)";
  private static final String IS_READY = "SELECT to_regclass('telegram_message') IS NOT NULL";
  private static final String FIND = "SELECT message_id FROM telegram_message "
      + "WHERE launch_id = :launch AND rule_id = :rule AND chat = :chat AND NOT " + IS_OLD;

  private final NamedParameterJdbcTemplate database;
  private final TransactionOperations transaction;

  /**
   * @param transaction runs a part of the current transaction. An error must not spoil the transaction of ReportPortal, and
   *                    a separate transaction would need a second connection
   */
  public SentMessages(DataSource dataSource, TransactionOperations transaction) {
    this.transaction = transaction;
    this.database = new NamedParameterJdbcTemplate(dataSource);
  }

  /**
   * The messages are already in the chats, so an error only adds one line to the log for each message.
   *
   * @param sent the ids of the messages, in the order of the rules. The same order in every transaction prevents deadlocks
   */
  public void remember(Map<TelegramMessage, Long> sent) {
    if (sent.isEmpty()) {
      return;
    }
    try {
      transaction.executeWithoutResult(status -> {
        /* Run this every time: a rollback of an earlier transaction may have removed the table. */
        database.getJdbcOperations().execute(PREPARE);
        sent.forEach((message, id) -> database.update(REMEMBER, Map.of("launch", message.launch().id(), "rule",
            message.ruleId(), "chat", getChat(message), "message", id)));
        database.getJdbcOperations().update(FORGET);
      });
    } catch (RuntimeException e) {
      sent.keySet().forEach(message -> LOGGER.warn("The message of {} is sent, but cannot be replied to later", message, e));
    }
  }

  /**
   * Does not create the table: other transactions would have to wait for the end of this one.
   *
   * @return the id of the last message about the launch in the current chat of the rule
   */
  public Optional<Long> find(TelegramMessage message) {
    try {
      return transaction.execute(status -> {
        if (!Boolean.TRUE.equals(database.getJdbcOperations().queryForObject(IS_READY, Boolean.class))) {
          return Optional.empty();
        }
        return database.queryForList(FIND, Map.of("launch", message.launch().id(), "rule", message.ruleId(), "chat",
            getChat(message)), Long.class).stream().findFirst();
      });
    } catch (RuntimeException e) {
      LOGGER.warn("The message of {} to reply to is not found", message, e);
      return Optional.empty();
    }
  }

  /**
   * The id of a message is valid for one chat and one bot. The first part of a token is the id of the bot, and it stays the
   * same in a new token. The table stores only a hash of both.
   */
  private static String getChat(TelegramMessage message) {
    Address address = message.settings().address();
    return DigestUtils.sha256Hex(StringUtils.substringBefore(address.token(), ":") + " " + address.chat());
  }
}
