package com.epam.reportportal.extension.telegram.sender;

import static com.epam.reportportal.extension.telegram.TestSecrets.SECRETS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import ch.qos.logback.classic.Level;
import com.epam.reportportal.extension.telegram.DatabaseFixture;
import com.epam.reportportal.extension.telegram.TestLog;
import com.epam.reportportal.extension.telegram.TestMessages;
import com.epam.reportportal.extension.telegram.utils.PartialTransaction;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.sql.DataSource;
import org.apache.commons.codec.digest.DigestUtils;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class SentMessagesTest extends DatabaseFixture {

  private static final String KEY = "1:secret";
  private static final String CHAT = "-100123";

  @BeforeAll
  static void createReader() {
    database.execute("REVOKE CREATE ON SCHEMA public FROM PUBLIC; CREATE ROLE reader LOGIN");
  }

  @BeforeEach
  void dropTable() {
    database.execute("DROP TABLE IF EXISTS telegram_message");
  }

  @Test
  void findsLastMessageOfRuleAboutLaunch() {
    SentMessages messages = onServer(source);
    assertEquals(Optional.empty(), messages.find(message(5, 7, KEY, CHAT)));

    messages.remember(Map.of(message(5, 7, KEY, CHAT), 10L));
    messages.remember(Map.of(message(5, 7, KEY, CHAT), 11L));
    messages.remember(Map.of(message(5, 8, KEY, CHAT), 12L));
    messages.remember(Map.of(message(6, 7, KEY, CHAT), 13L));

    SentMessages another = onServer(source);
    assertEquals(Optional.of(11L), another.find(message(5, 7, KEY, CHAT)));
    assertEquals(Optional.of(12L), another.find(message(5, 8, KEY, CHAT)));
    assertEquals(Optional.of(13L), another.find(message(6, 7, KEY, CHAT)));
    assertEquals(Optional.empty(), another.find(message(6, 8, KEY, CHAT)));
  }

  /**
   * An id of a message means another message in another chat.
   */
  @Test
  void findsNothingForAnotherChatOrBot() {
    SentMessages messages = onServer(source);
    messages.remember(Map.of(message(5, 7, KEY, CHAT), 10L));

    assertEquals(Optional.of(10L), messages.find(message(5, 7, "1:next", CHAT)));
    assertEquals(Optional.empty(), messages.find(message(5, 7, "2:secret", CHAT)));
    assertEquals(Optional.empty(), messages.find(message(5, 7, KEY, "-200")));
    messages.remember(Map.of(message(5, 7, KEY, "-200"), 3L));
    assertEquals(Optional.of(3L), messages.find(message(5, 7, KEY, "-200")), "every chat has numbers of its own");
    messages.remember(Map.of(message(5, 7, KEY, CHAT), 1L));
    String saved = database.queryForList("SELECT * FROM telegram_message").toString();
    assertFalse(saved.contains("secret") || saved.contains(CHAT), saved);
  }

  @Test
  void isStartedBySeveralServersAtOnce() throws Exception {
    int servers = 8;
    CyclicBarrier start = new CyclicBarrier(servers);
    ExecutorService threads = Executors.newFixedThreadPool(servers);
    try {
      List<Future<?>> sendings = new ArrayList<>();
      for (int server = 1; server <= servers; server++) {
        TelegramMessage message = message(server, 7, KEY, CHAT);
        sendings.add(threads.submit(() -> {
          start.await();
          onServer(source).remember(Map.of(message, message.launch().id()));
          return null;
        }));
      }
      for (Future<?> sending : sendings) {
        sending.get();
      }
    } finally {
      threads.shutdownNow();
    }
    assertEquals(servers, database.queryForObject("SELECT count(*) FROM telegram_message", Integer.class));
  }

  @Test
  void forgetsOldMessages() {
    SentMessages messages = onServer(source);
    messages.remember(Map.of(message(5, 7, KEY, CHAT), 10L));
    messages.remember(Map.of(message(6, 7, KEY, CHAT), 11L));
    database.update("UPDATE telegram_message SET sent_at = now() - INTERVAL '91 days' WHERE launch_id = 5");
    assertEquals(Optional.empty(), messages.find(message(5, 7, KEY, CHAT)));

    messages.remember(Map.of(message(8, 7, KEY, CHAT), 12L));
    assertEquals(List.of(6L, 8L),
        database.queryForList("SELECT launch_id FROM telegram_message ORDER BY 1", Long.class));
  }

  /**
   * PostgreSQL would not commit the transaction of ReportPortal after an error in it. This user of the database may not
   * create tables.
   */
  @Test
  void errorIsKeptFromTransactionAround() {
    DataSource limited = postgres.getDatabase("reader", "postgres");
    SentMessages messages = onServer(limited);
    new TransactionTemplate(new DataSourceTransactionManager(limited)).executeWithoutResult(status -> {
      messages.remember(Map.of(message(5, 7, KEY, CHAT), 10L));
      assertEquals(Optional.empty(), messages.find(message(5, 7, KEY, CHAT)));
      assertEquals(1, new JdbcTemplate(limited).queryForObject("SELECT 1", Integer.class));
    });

    onServer(source).remember(Map.of(message(5, 7, KEY, CHAT), 10L));
    database.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON telegram_message TO reader");
    assertEquals(Optional.of(10L), messages.find(message(5, 7, KEY, CHAT)), "it goes on when the table is there");
  }

  /**
   * README promises that the table appears only with the first message that may get a reply.
   */
  @Test
  void makesNoTableForNothing() {
    onServer(source).remember(Map.of());
    assertNull(database.queryForObject("SELECT to_regclass('telegram_message')", String.class));
  }

  @Test
  void namesEveryMessageItCannotRemember() {
    try (TestLog log = new TestLog(SentMessages.class)) {
      onServer(postgres.getDatabase("reader", "postgres"))
          .remember(Map.of(message(5, 7, KEY, CHAT), 10L, message(5, 8, KEY, CHAT), 11L));
      assertEquals(2, log.getMessages(Level.WARN).stream().filter(line -> line.endsWith("cannot be replied to later"))
          .count(), log.getMessages().toString());
    }
  }

  /**
   * Otherwise a command would hold one connection and wait for a second one.
   */
  @Test
  void needsNoOtherConnection() {
    SentMessages messages = onServer(source);
    new TransactionTemplate(new DataSourceTransactionManager(source)).executeWithoutResult(status -> {
      messages.remember(Map.of(message(5, 7, KEY, CHAT), 10L));
      assertEquals(Optional.of(10L), messages.find(message(5, 7, KEY, CHAT)));
      assertEquals(Optional.empty(), onServer(source).find(message(5, 8, KEY, CHAT)), "of the same transaction");
      status.setRollbackOnly();
    });
    assertEquals(Optional.empty(), messages.find(message(5, 7, KEY, CHAT)));
    assertNull(database.queryForObject("SELECT to_regclass('telegram_message')", String.class));
    messages.remember(Map.of(message(5, 7, KEY, CHAT), 11L));
    assertEquals(Optional.of(11L), messages.find(message(5, 7, KEY, CHAT)), "the table is made again");
  }

  /**
   * A command keeps its transaction open while it sends, and other transactions delete old messages too.
   */
  @Test
  void doesNotWaitForAnotherCommandToForget() {
    onServer(source).remember(Map.of(message(1, 7, KEY, CHAT), 10L));
    database.update("UPDATE telegram_message SET sent_at = now() - INTERVAL '91 days'");
    TransactionTemplate command = new TransactionTemplate(new DataSourceTransactionManager(source));
    command.executeWithoutResult(status -> {
      onServer(source).remember(Map.of(message(2, 7, KEY, CHAT), 11L));
      assertTimeoutPreemptively(Duration.ofMinutes(1),
          () -> onServer(source).remember(Map.of(message(3, 7, KEY, CHAT), 12L)));
    });
    assertEquals(List.of(2L, 3L), database.queryForList("SELECT launch_id FROM telegram_message ORDER BY 1", Long.class));
  }

  private static SentMessages onServer(DataSource source) {
    return new SentMessages(source, new PartialTransaction(new DataSourceTransactionManager(source), source),
        SECRETS::createMark);
  }

  private static TelegramMessage message(long launchId, long ruleId, String key, String chat) {
    return TestMessages.message(ruleId, "nightly", launchId, Map.of("chatId", chat, "apiKey", key), "text");
  }

  /**
   * The id of a bot is not a secret, and the numbers of chats can be tried one by one.
   */
  @Test
  void savesMarkThatNeedsKey() {
    onServer(source).remember(Map.of(message(5, 7, KEY, CHAT), 10L));
    String saved = database.queryForObject("SELECT chat FROM telegram_message", String.class);
    assertNotEquals(DigestUtils.sha256Hex("1 " + CHAT), saved);
    assertEquals(SECRETS.createMark("1 " + CHAT), saved);
  }

  /**
   * The rows of version 1.0.9: old ones, and new ones of a server that is not updated yet.
   */
  @Test
  void findsMessageOfEarlierVersion() {
    onServer(source).remember(Map.of(message(5, 7, KEY, CHAT), 10L));
    database.update("UPDATE telegram_message SET message_id = 20, chat = ?", DigestUtils.sha256Hex("1 " + CHAT));
    SentMessages messages = onServer(source);
    assertEquals(Optional.of(20L), messages.find(message(5, 7, KEY, CHAT)));
    assertEquals(Optional.empty(), messages.find(message(5, 7, KEY, "-200")));

    messages.remember(Map.of(message(5, 7, KEY, CHAT), 15L));
    assertEquals(Optional.of(20L), messages.find(message(5, 7, KEY, CHAT)), "a later message is not lost");
    messages.remember(Map.of(message(5, 7, KEY, CHAT), 21L));
    assertEquals(Optional.of(21L), messages.find(message(5, 7, KEY, CHAT)));
    assertEquals(SECRETS.createMark("1 " + CHAT),
        database.queryForObject("SELECT chat FROM telegram_message", String.class));
  }
}
