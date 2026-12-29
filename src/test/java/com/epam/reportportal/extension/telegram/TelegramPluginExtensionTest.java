package com.epam.reportportal.extension.telegram;

import static com.epam.reportportal.extension.telegram.TestSecrets.SECRETS;
import static com.epam.reportportal.extension.telegram.TestWaiting.waitFor;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.event.LaunchFinishedPluginEvent;
import com.epam.reportportal.extension.event.PluginEvent;
import com.epam.reportportal.extension.telegram.analysis.StoppedLaunches;
import com.epam.reportportal.extension.telegram.rule.RuleDetails;
import com.epam.ta.reportportal.entity.integration.IntegrationType;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Starts and stops the plugin as ReportPortal does.
 */
class TelegramPluginExtensionTest extends PluginFixture {

  @Test
  void makesNoTableUntilTriageIsUsed() {
    try (AnnotationConfigApplicationContext context = createContext()) {
      start(context);
      assertEquals(0, database.queryForObject("SELECT count(*) FROM pg_tables WHERE tablename = 'telegram_message'",
          Integer.class));
    }
  }

  @Test
  void addsSwitchToProjectsThatLackIt() {
    try (AnnotationConfigApplicationContext context = createContext()) {
      start(context);
      assertEquals(Map.of("true", 50L), countSwitches());

      database.update("UPDATE project_attribute SET value = 'false' WHERE project_id = 1");
      database.update("INSERT INTO project VALUES (51)");
      start(context);
      assertEquals(Map.of("true", 50L, "false", 1L), countSwitches());
    }
  }

  @Test
  void encryptsTokensOfSavedRules() throws InterruptedException {
    database.update("INSERT INTO sender_case VALUES (1, 1, 'telegram', '{\"options\": {\"apiKey\": \"1:key\"}}')");
    try (AnnotationConfigApplicationContext context = createContext()) {
      start(context);
      assertTrue(waitFor(() -> !"1:key".equals(getToken())));
      assertEquals("1:key", SECRETS.decrypt(1L, RuleDetails.TOKEN, getToken()));
    }
  }

  /**
   * ReportPortal loads a plugin inside a transaction. After an error the database would refuse all the other queries of this
   * transaction.
   */
  @Test
  void keepsTransactionItIsLoadedInWhenRulesCannotBeEncrypted() {
    database.execute("DROP TABLE sender_case");
    try (AnnotationConfigApplicationContext context = createContext()) {
      new TransactionTemplate(new DataSourceTransactionManager(source)).executeWithoutResult(status -> {
        start(context);
        assertEquals(50, database.queryForObject("SELECT count(*) FROM project", Integer.class));
      });
      assertEquals(Map.of("true", 50L), countSwitches());
    }
  }

  private static String getToken() {
    return database.queryForObject("SELECT rule_details #>> '{options,apiKey}' FROM sender_case WHERE id = 1", String.class);
  }

  @Test
  void startsOnSeveralServersAtOnce() throws Exception {
    int servers = 6;
    ExecutorService threads = Executors.newFixedThreadPool(servers);
    try (AnnotationConfigApplicationContext context = createContext()) {
      for (int round = 0; round < 10; round++) {
        database.execute("TRUNCATE project_attribute, attribute");
        CountDownLatch ready = new CountDownLatch(servers);
        List<Future<?>> starts = new ArrayList<>();
        for (int server = 0; server < servers; server++) {
          starts.add(threads.submit(() -> {
            ready.countDown();
            ready.await();
            return start(context);
          }));
        }
        for (Future<?> start : starts) {
          start.get(20, TimeUnit.SECONDS);
        }
        assertEquals(1, database.queryForObject("SELECT count(*) FROM attribute", Integer.class));
        assertEquals(Map.of("true", 50L), countSwitches());
      }
    } finally {
      threads.shutdownNow();
    }
  }

  @Test
  void leavesNoListenersWhenItFailsToStart() throws InterruptedException {
    try (AnnotationConfigApplicationContext context = createContext()) {
      database.execute("ALTER TABLE attribute RENAME TO hidden");
      assertThrows(BeanCreationException.class, () -> start(context));
      database.execute("ALTER TABLE hidden RENAME TO attribute");
      TelegramPluginExtension extension = start(context);

      context.publishEvent(new LaunchFinishedPluginEvent(1L, 1L, ""));
      assertTrue(waitFor(() -> transactions.get() > 0));
      extension.destroy();
      assertTrue(waitFor(() -> findThreads().isEmpty()), "the plugin that has failed to start works");
      assertEquals(1, transactions.get());
    }
  }

  @Test
  void savesWhatIsShownAboutItOnceItIsLoaded() {
    try (AnnotationConfigApplicationContext context = createContext()) {
      start(context);
      context.publishEvent(new PluginEvent("telegram", "unload"));
      context.publishEvent(new PluginEvent("slack", "load"));
      assertEquals(List.of(), saved);
      context.publishEvent(new PluginEvent("telegram", "load"));
      assertEquals(1, saved.size());
      assertEquals("main.js", ((Map<?, ?>) ((IntegrationType) saved.get(0)).getDetails().getDetails()
          .get("binaryData")).get("main"));
    }
  }

  /**
   * The settings page and README use these names.
   */
  @Test
  void hasItsCommands() {
    try (AnnotationConfigApplicationContext context = createContext()) {
      TelegramPluginExtension extension = start(context);
      for (String name : List.of("previewMessage", "sendReport", "sendReply", "hideSecrets", "showChats")) {
        assertEquals(name, extension.getCommonCommand(name).getName());
      }
    }
  }

  @Test
  void hasNoOtherCommands() throws IOException {
    try (AnnotationConfigApplicationContext context = createContext()) {
      assertEquals(new HashSet<>(Contract.read().getNames("commands")),
          new HashSet<>((List<?>) start(context).getPluginParams().get("commonCommands")));
    }
  }

  @Test
  void hearsNothingAfterItIsStopped() throws InterruptedException {
    try (AnnotationConfigApplicationContext context = createContext(); TestLog log = new TestLog(StoppedLaunches.class)) {
      TelegramPluginExtension extension = start(context);
      extension.destroy();
      context.publishEvent(new LaunchFinishedPluginEvent(1L, 1L, ""));
      context.publishEvent(new PluginEvent("telegram", "load"));
      assertEquals(List.of(), log.getMessages(), "a launch it hears of would be named there");
      assertTrue(waitFor(() -> findThreads().isEmpty()));
      assertEquals(0, transactions.get());
      assertEquals(List.of(), saved);
      assertNull(extension.getIntegrationCommand("any"));
    }
  }

  private static Map<String, Long> countSwitches() {
    Map<String, Long> counts = new HashMap<>();
    database.query("SELECT p.value, count(*) AS total FROM project_attribute p JOIN attribute a ON a.id = p.attribute_id "
        + "WHERE a.name = 'notifications.telegram.enabled' GROUP BY 1", row -> {
          counts.put(row.getString("value"), row.getLong("total"));
        });
    return counts;
  }
}
