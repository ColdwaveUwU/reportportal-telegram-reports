package com.epam.reportportal.extension.telegram.sender;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.epam.reportportal.extension.telegram.TestDatabase;
import com.epam.reportportal.extension.telegram.rule.RuleSettings;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

class SentMessagesTest {

  private static final String KEY = "1:secret";
  private static final String CHAT = "-100123";

  private static EmbeddedPostgres postgres;
  private static DataSource source;
  private static JdbcTemplate database;

  @BeforeAll
  static void start() throws IOException {
    postgres = TestDatabase.start();
    source = postgres.getPostgresDatabase();
    database = new JdbcTemplate(source);
    database.execute("REVOKE CREATE ON SCHEMA public FROM PUBLIC; CREATE ROLE reader LOGIN");
  }

  @AfterAll
  static void stop() throws IOException {
    postgres.close();
  }

  @BeforeEach
  void dropTable() {
    database.execute("DROP TABLE IF EXISTS telegram_message");
  }

  @Test
  void findsLastMessageOfRuleAboutLaunch() {
    SentMessages messages = onServer(source);
    assertEquals(Optional.empty(), messages.find(message(5, 7, KEY, CHAT)));

    messages.remember(message(5, 7, KEY, CHAT), 10);
    messages.remember(message(5, 7, KEY, CHAT), 11);
    messages.remember(message(5, 8, KEY, CHAT), 12);
    messages.remember(message(6, 7, KEY, CHAT), 13);

    SentMessages another = onServer(source);
    assertEquals(Optional.of(11L), another.find(message(5, 7, KEY, CHAT)));
    assertEquals(Optional.of(12L), another.find(message(5, 8, KEY, CHAT)));
    assertEquals(Optional.of(13L), another.find(message(6, 7, KEY, CHAT)));
    assertEquals(Optional.empty(), another.find(message(6, 8, KEY, CHAT)));
  }

  /**
   * An id of a message is of another message in another chat.
   */
  @Test
  void findsNothingForAnotherChatOrBot() {
    SentMessages messages = onServer(source);
    messages.remember(message(5, 7, KEY, CHAT), 10);

    assertEquals(Optional.of(10L), messages.find(message(5, 7, "1:the next token of the bot", CHAT)));
    assertEquals(Optional.empty(), messages.find(message(5, 7, "2:secret", CHAT)));
    assertEquals(Optional.empty(), messages.find(message(5, 7, KEY, "-200")));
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
          onServer(source).remember(message, message.launchId());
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
    messages.remember(message(5, 7, KEY, CHAT), 10);
    messages.remember(message(6, 7, KEY, CHAT), 11);
    database.update("UPDATE telegram_message SET sent_at = now() - INTERVAL '91 days' WHERE launch_id = 5");
    assertEquals(Optional.empty(), messages.find(message(5, 7, KEY, CHAT)));

    messages.remember(message(8, 7, KEY, CHAT), 12);
    assertEquals(List.of(6L, 8L),
        database.queryForList("SELECT launch_id FROM telegram_message ORDER BY 1", Long.class));
  }

  /**
   * ReportPortal runs a command in a transaction of its own, which PostgreSQL would not commit after an error in it. Here the
   * user of the database may not make a table.
   */
  @Test
  void errorIsKeptFromTransactionAround() {
    DataSource limited = postgres.getDatabase("reader", "postgres");
    SentMessages messages = onServer(limited);
    new TransactionTemplate(new DataSourceTransactionManager(limited)).executeWithoutResult(status -> {
      messages.remember(message(5, 7, KEY, CHAT), 10);
      assertEquals(Optional.empty(), messages.find(message(5, 7, KEY, CHAT)));
      assertEquals(1, new JdbcTemplate(limited).queryForObject("SELECT 1", Integer.class));
    });

    onServer(source).remember(message(5, 7, KEY, CHAT), 10);
    database.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON telegram_message TO reader");
    assertEquals(Optional.of(10L), messages.find(message(5, 7, KEY, CHAT)), "it goes on when the table is there");
  }

  private static SentMessages onServer(DataSource source) {
    TransactionTemplate transaction = new TransactionTemplate(new DataSourceTransactionManager(source));
    transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    return new SentMessages(source, transaction);
  }

  private static TelegramMessage message(long launchId, long ruleId, String key, String chat) {
    return new TelegramMessage(1L, ruleId, "nightly", launchId, RuleSettings.of(Map.of("chatId", chat, "apiKey", key)),
        "text");
  }
}
