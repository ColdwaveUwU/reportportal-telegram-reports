package com.epam.reportportal.extension.telegram.rule;

import static com.epam.reportportal.extension.telegram.TestSecrets.SECRETS;
import static com.epam.reportportal.extension.telegram.TestWaiting.waitFor;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ch.qos.logback.classic.Level;
import com.epam.reportportal.extension.telegram.DatabaseFixture;
import com.epam.reportportal.extension.telegram.TestLog;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.jasypt.encryption.StringEncryptor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SecretsWatchTest extends DatabaseFixture {

  private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor();
  private final TestLog log = new TestLog(SecretsWatch.class);

  @BeforeEach
  void createTable() {
    database.execute("DROP TABLE IF EXISTS sender_case; CREATE TABLE sender_case (id BIGINT PRIMARY KEY, "
        + "project_id BIGINT, rule_type VARCHAR(55), rule_details JSONB)");
  }

  /**
   * A running round could encrypt the rules of the next test.
   */
  @AfterEach
  void stop() throws InterruptedException {
    executor.shutdownNow();
    assertTrue(executor.awaitTermination(20, TimeUnit.SECONDS));
    log.close();
  }

  /**
   * The value may stay in the activity of the project, where the plugin cannot hide it.
   */
  @Test
  void advisesToRevokeTokenThatWasPlain() {
    database.update("""
        INSERT INTO sender_case VALUES
          (11, 4, 'telegram', '{"options": {"apiKey": "1:plain", "chatId": "-100500"}}'),
          (12, 4, 'telegram', '{"options": {"chatId": "-100500"}}')""");
    try (TestLog warnings = new TestLog(SavedSecrets.class)) {
      assertEquals(3, new SavedSecrets(SECRETS, source).encrypt());
      new SavedSecrets(SECRETS, source).encrypt();
      assertEquals(1, warnings.getMessages().size(), warnings.getMessages().toString());
      String warning = warnings.getMessages(Level.WARN).get(0);
      assertTrue(warning.startsWith("The bot token of rule 11 in project 4 was saved as plain text"), warning);
      assertTrue(warning.contains("/revoke") && !warning.contains("1:plain") && !warning.contains("100500"), warning);
    }
  }

  @Test
  void hidesTokensAndChatsOfSavedRules() {
    String foreign = SECRETS.encrypt(3L, RuleDetails.TOKEN, "3:key");
    database.update("""
        INSERT INTO sender_case VALUES
          (1, 1, 'telegram', '{"options": {"apiKey": "1:key", "chatId": -100, "messageTemplate": "a b", "comparedBy": []}}'),
          (2, 2, 'telegram', jsonb_build_object('options', jsonb_build_object('apiKey', CAST(? AS TEXT)))),
          (3, 2, 'telegram', '{"options": {"chatId": ""}}'),
          (4, 2, 'telegram', NULL),
          (5, 1, 'slack', '{"options": {"apiKey": "plain"}}')""", foreign);

    assertEquals(2, new SavedSecrets(SECRETS, source).encrypt());
    List<String> once = database.queryForList("SELECT rule_details::text FROM sender_case ORDER BY id", String.class);
    assertEquals(0, new SavedSecrets(SECRETS, source).encrypt());
    assertEquals(once, database.queryForList("SELECT rule_details::text FROM sender_case ORDER BY id", String.class));

    assertTrue(getOption(1, "apiKey").startsWith("enc:"));
    assertEquals("1:key", SECRETS.decrypt(1L, RuleDetails.TOKEN, getOption(1, "apiKey")));
    assertTrue(getOption(1, "chatId").startsWith("enc:"));
    assertEquals("-100", SECRETS.decrypt(1L, RuleDetails.CHAT, getOption(1, "chatId")));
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
    assertEquals(0, new SavedSecrets(new RuleSecrets(slow), source).encrypt());
    assertEquals("1:new", getOption(1, "apiKey"));
  }

  /**
   * The transaction of the user is still open when the plugin gets to the same rule.
   */
  @Test
  void keepsWhatUserSavesMeanwhile() throws Exception {
    saveToken("1:old");
    assertEquals(1, hideWhileUserSaves("1:old", "new text"));
    assertEquals("new text", getOption(1, "messageTemplate"));
    assertEquals("1:old", SECRETS.decrypt(1L, RuleDetails.TOKEN, getOption(1, "apiKey")));

    saveToken("1:old");
    assertEquals(0, hideWhileUserSaves("1:new", "new text"));
    assertEquals("1:new", getOption(1, "apiKey"));
  }

  private int hideWhileUserSaves(String token, String text) throws Exception {
    try (Connection user = source.getConnection(); PreparedStatement saving = user.prepareStatement(
        "UPDATE sender_case SET rule_details = jsonb_build_object('options', jsonb_build_object('apiKey', CAST(? AS TEXT), "
            + "'messageTemplate', CAST(? AS TEXT)))")) {
      user.setAutoCommit(false);
      saving.setString(1, token);
      saving.setString(2, text);
      saving.executeUpdate();
      Future<Integer> hidden = executor.submit(() -> new SavedSecrets(SECRETS, source).encrypt());
      assertTrue(waitFor(() -> database.queryForObject("SELECT EXISTS (SELECT 1 FROM pg_locks WHERE NOT granted)",
          Boolean.class)));
      user.commit();
      return hidden.get(20, TimeUnit.SECONDS);
    }
  }

  @Test
  void hidesOnceWhenSeveralServersDo() throws Exception {
    database.update("INSERT INTO sender_case SELECT id, 1, 'telegram', jsonb_build_object('options', "
        + "jsonb_build_object('apiKey', id || ':key')) FROM generate_series(1, 50) id");
    ExecutorService servers = Executors.newFixedThreadPool(3);
    try {
      int hidden = 0;
      Callable<Integer> hiding = () -> new SavedSecrets(SECRETS, source).encrypt();
      for (Future<Integer> server : servers.invokeAll(List.of(hiding, hiding, hiding))) {
        hidden += server.get();
      }
      assertEquals(50, hidden);
    } finally {
      servers.shutdownNow();
    }
    for (int id = 1; id <= 50; id++) {
      assertEquals(id + ":key", SECRETS.decrypt(1L, RuleDetails.TOKEN, getOption(id, "apiKey")));
    }
  }

  @Test
  void hidesTokenBesideRulesThatCannotBeRead() {
    saveToken("1:key");
    database.update("""
        INSERT INTO sender_case VALUES
          (2, 1, 'telegram', '{"options": {"apiKey": "enc:damaged"}}'),
          (3, 1, 'telegram', '{"options": {"apiKey": " enc:damaged "}}'),
          (4, 1, 'telegram', '{"options": []}'), (5, 1, 'telegram', '[]')""");
    assertEquals(1, new SavedSecrets(SECRETS, source).encrypt());
    assertEquals("1:key", SECRETS.decrypt(1L, RuleDetails.TOKEN, getOption(1, "apiKey")));
    assertEquals("enc:damaged", getOption(2, "apiKey"));
    assertEquals(0, new SavedSecrets(SECRETS, source).encrypt());
  }

  /**
   * ReportPortal writes the rules of a project back in the state it has read them.
   */
  @Test
  void hidesAgainWhatIsWrittenBack() throws InterruptedException {
    saveToken("1:key");
    watch(new SavedSecrets(SECRETS, source));
    assertTrue(waitFor(() -> getOption(1, "apiKey").startsWith("enc:")));
    saveToken("1:key");
    assertTrue(waitFor(() -> getOption(1, "apiKey").startsWith("enc:")));
    assertEquals("1:key", SECRETS.decrypt(1L, RuleDetails.TOKEN, getOption(1, "apiKey")));
  }

  @Test
  void goesOnAfterFailuresAndNamesThemOnce() throws InterruptedException {
    saveToken("1:key");
    AtomicInteger tries = new AtomicInteger();
    watch(new SavedSecrets(SECRETS, source) {
      @Override
      public int encrypt() {
        return switch (tries.incrementAndGet()) {
          case 1, 2 -> throw new IllegalStateException("no key yet");
          case 3, 4 -> throw new NoClassDefFoundError("only this time");
          default -> super.encrypt();
        };
      }
    });
    assertTrue(waitFor(() -> getOption(1, "apiKey").startsWith("enc:")));
    assertEquals(1, log.getMessages(Level.ERROR).size());
    assertTrue(log.getMessages().stream().noneMatch(line -> line.contains("1:key")));
  }

  private void watch(SavedSecrets saved) {
    new SecretsWatch(saved).start(executor, Duration.ofMillis(10));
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
