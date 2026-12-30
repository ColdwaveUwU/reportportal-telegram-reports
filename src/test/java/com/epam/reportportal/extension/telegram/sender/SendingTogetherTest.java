package com.epam.reportportal.extension.telegram.sender;

import static com.epam.reportportal.extension.telegram.TestSecrets.SECRETS;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.epam.reportportal.extension.telegram.DatabaseFixture;
import com.epam.reportportal.extension.telegram.TestMessages;
import com.epam.reportportal.extension.telegram.TestTelegram;
import com.epam.reportportal.extension.telegram.TestTelegram.Answer;
import com.epam.reportportal.extension.telegram.utils.PartialTransaction;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Checks what other transactions see and wait for while a command is sending. A command works in a transaction of
 * ReportPortal, and Telegram may be slow.
 */
class SendingTogetherTest extends DatabaseFixture {

  private final List<String> texts = new ArrayList<>();
  private int ids;
  /** Runs when the command sends its last message. */
  private Runnable meanwhile = () -> { };
  private final TelegramSender sender = new TelegramSender(new TelegramApi(new TestTelegram((address, message) -> {
    if ("last".equals(message.get("text"))) {
      meanwhile.run();
    }
    texts.add(message.get("text") + (message.containsKey("reply_parameters") ? " as a reply" : ""));
    return new Answer(200, "{\"ok\":true,\"result\":{\"message_id\":" + ++ids + "}}");
  }), "http://telegram.example"), new SentMessages(source,
      new PartialTransaction(new DataSourceTransactionManager(source), source), SECRETS::createMark));

  @BeforeEach
  void dropTable() {
    database.execute("DROP TABLE IF EXISTS telegram_message");
  }

  /**
   * Creating the table must not block the others either, so the first round starts without it. The others send later than
   * the command does, so a reply must go to their message.
   */
  @Test
  void neitherQueueNorAnotherCommandWaitsForCommand() {
    for (int round = 1; round <= 2; round++) {
      meanwhile = () -> {
        meanwhile = () -> { };
        assertDone(() -> sender.send(message(7, "of the queue")));
        assertDone(() -> inTransaction(() -> sender.sendAll(List.of(message(7, "of another command")))));
        assertDone(() -> inTransaction(() -> sender.replyAll(List.of(message(7, "of a reply")))));
      };
      inTransaction(() -> sender.sendAll(List.of(message(7, "first"), message(8, "last"))));
      assertEquals(List.of("first", "of the queue", "of another command", "of a reply as a reply", "last"), texts);
      int before = (round - 1) * texts.size();
      assertEquals(List.of("7: " + (before + 3), "8: " + (before + 5)), readTable("rule_id"));
      texts.clear();
    }
  }

  @Test
  void replyBeforeAnythingIsSentDoesNotHoldUpOthers() {
    meanwhile = () -> {
      meanwhile = () -> { };
      assertDone(() -> sender.send(message(7, "of the queue")));
    };
    inTransaction(() -> sender.replyAll(List.of(message(7, "first"), message(8, "last"))));
    assertEquals(List.of("first", "of the queue", "last"), texts);
  }

  /**
   * Every transaction writes the rows in the same order, so there are no deadlocks.
   */
  @Test
  void remembersInOrderOfRules() {
    inTransaction(() -> sender.sendAll(List.of(message(9, "a"), message(7, "b"), message(8, "c"))));
    assertEquals(List.of("9: 1", "7: 2", "8: 3"), readTable("ctid"));
    assertEquals(Optional.empty(), sender.replyAll(List.of(message(7, "d"))).get(0).failure());
    assertEquals("d as a reply", texts.get(3));
  }

  private static List<String> readTable(String order) {
    return database.queryForList("SELECT rule_id || ': ' || message_id FROM telegram_message ORDER BY " + order,
        String.class);
  }

  private static void inTransaction(Runnable command) {
    new TransactionTemplate(new DataSourceTransactionManager(source)).executeWithoutResult(status -> command.run());
  }

  private static void assertDone(Runnable action) {
    CompletableFuture.runAsync(action).orTimeout(1, TimeUnit.MINUTES).join();
  }

  private static TelegramMessage message(long ruleId, String text) {
    return TestMessages.message(ruleId, "rule " + ruleId, 5,
        Map.of("chatId", "-1", "apiKey", "1:key", "triage", true), text);
  }
}
