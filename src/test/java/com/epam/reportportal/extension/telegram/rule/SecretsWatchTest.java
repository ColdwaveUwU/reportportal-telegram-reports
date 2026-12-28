package com.epam.reportportal.extension.telegram.rule;

import static com.epam.reportportal.extension.telegram.TestSecrets.SECRETS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.epam.reportportal.extension.telegram.TestDatabase;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.jasypt.encryption.StringEncryptor;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;

class SecretsWatchTest {

  private static final Logger LOGGER = (Logger) LoggerFactory.getLogger(SecretsWatch.class);

  private static EmbeddedPostgres postgres;
  private static DataSource source;
  private static JdbcTemplate database;

  private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor();
  private final ListAppender<ILoggingEvent> log = new ListAppender<>();

  @BeforeAll
  static void startDatabase() throws IOException {
    postgres = TestDatabase.start();
    source = postgres.getPostgresDatabase();
    database = new JdbcTemplate(source);
  }

  @AfterAll
  static void stopDatabase() throws IOException {
    postgres.close();
  }

  @BeforeEach
  void createTable() {
    database.execute("DROP TABLE IF EXISTS sender_case; CREATE TABLE sender_case (id BIGINT PRIMARY KEY, "
        + "project_id BIGINT, rule_type VARCHAR(55), rule_details JSONB)");
    LOGGER.addAppender(log);
    log.start();
  }

  /**
   * A round that is under way would encrypt the rules of the next test.
   */
  @AfterEach
  void stop() throws InterruptedException {
    executor.shutdownNow();
    assertTrue(executor.awaitTermination(20, TimeUnit.SECONDS));
    LOGGER.detachAppender(log);
  }

  @Test
  void hidesTokensAndChatsOfSavedRules() {
    String foreign = SECRETS.hide(3L, RuleSecrets.TOKEN, "3:key");
    database.update("""
        INSERT INTO sender_case VALUES
          (1, 1, 'telegram', '{"options": {"apiKey": "1:key", "chatId": -100, "messageTemplate": "a b", "comparedBy": []}}'),
          (2, 2, 'telegram', jsonb_build_object('options', jsonb_build_object('apiKey', CAST(? AS TEXT)))),
          (3, 2, 'telegram', '{"options": {"chatId": ""}}'),
          (4, 2, 'telegram', NULL),
          (5, 1, 'slack', '{"options": {"apiKey": "plain"}}')""", foreign);

    assertEquals(2, SECRETS.hideInSavedRules(source));
    List<String> once = database.queryForList("SELECT rule_details::text FROM sender_case ORDER BY id", String.class);
    assertEquals(0, SECRETS.hideInSavedRules(source));
    assertEquals(once, database.queryForList("SELECT rule_details::text FROM sender_case ORDER BY id", String.class));

    assertTrue(getOption(1, "apiKey").startsWith("enc:"));
    assertEquals("1:key", SECRETS.show(1L, RuleSecrets.TOKEN, getOption(1, "apiKey")));
    assertTrue(getOption(1, "chatId").startsWith("enc:"));
    assertEquals("-100", SECRETS.show(1L, RuleSecrets.CHAT, getOption(1, "chatId")));
    assertEquals("a b[]", getOption(1, "messageTemplate") + getOption(1, "comparedBy"));
    assertEquals(foreign, getOption(2, "apiKey"));
    assertNull(getOption(2, "chatId"));
    assertEquals("", getOption(3, "chatId"));
    assertEquals("plain", getOption(5, "apiKey"));
  }

  @Test
  void keepsRuleThatIsChangedWhileItIsEncrypted() {
    saveToken("1:old");
    StringEncryptor slow = new StringEncryptor() {
      @Override
      public String encrypt(String text) {
        return text;
      }

      @Override
      public String decrypt(String text) {
        saveToken("1:new");
        return text;
      }
    };
    assertEquals(0, new RuleSecrets(slow).hideInSavedRules(source));
    assertEquals("1:new", getOption(1, "apiKey"));
  }

  /**
   * ReportPortal writes the rules of a project back as they were when it read them.
   */
  @Test
  void hidesAgainWhatIsWrittenBack() throws InterruptedException {
    saveToken("1:key");
    watch(() -> SECRETS);
    waitUntil(() -> getOption(1, "apiKey").startsWith("enc:"));
    saveToken("1:key");
    waitUntil(() -> getOption(1, "apiKey").startsWith("enc:"));
    assertEquals("1:key", SECRETS.show(1L, RuleSecrets.TOKEN, getOption(1, "apiKey")));
  }

  @Test
  void goesOnAfterFailuresAndNamesThemOnce() throws InterruptedException {
    saveToken("1:key");
    AtomicInteger tries = new AtomicInteger();
    watch(() -> {
      switch (tries.incrementAndGet()) {
        case 1, 2 -> throw new IllegalStateException("no key yet");
        case 3, 4 -> throw new NoClassDefFoundError("only this time");
        default -> {
          return SECRETS;
        }
      }
    });
    waitUntil(() -> getOption(1, "apiKey").startsWith("enc:"));
    assertEquals(1, log.list.stream().filter(event -> event.getLevel() == Level.ERROR).count());
    assertTrue(log.list.stream().noneMatch(event -> event.getFormattedMessage().contains("1:key")));
  }

  private void watch(Supplier<RuleSecrets> secrets) {
    new SecretsWatch(secrets, source).start(executor, Duration.ofMillis(10));
  }

  private static void waitUntil(Supplier<Boolean> condition) throws InterruptedException {
    for (int time = 0; time < 1000 && !condition.get(); time++) {
      Thread.sleep(10);
    }
    assertTrue(condition.get());
  }

  private static void saveToken(String token) {
    database.update("INSERT INTO sender_case VALUES (1, 1, 'telegram', jsonb_build_object('options', "
        + "jsonb_build_object('apiKey', CAST(? AS TEXT)))) ON CONFLICT (id) DO UPDATE SET "
        + "rule_details = EXCLUDED.rule_details", token);
  }

  private static String getOption(long ruleId, String name) {
    return database.queryForObject("SELECT rule_details #>> ARRAY['options', ?] FROM sender_case WHERE id = ?",
        String.class, name, ruleId);
  }
}
