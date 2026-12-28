package com.epam.reportportal.extension.telegram;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.epam.reportportal.extension.common.IntegrationTypeProperties;
import com.epam.reportportal.extension.event.LaunchFinishedPluginEvent;
import com.epam.reportportal.extension.event.PluginEvent;
import com.epam.ta.reportportal.dao.IntegrationTypeRepository;
import com.epam.ta.reportportal.dao.LaunchRepository;
import com.epam.ta.reportportal.dao.ProjectRepository;
import com.epam.ta.reportportal.dao.TestItemRepository;
import com.epam.ta.reportportal.dao.UserRepository;
import com.epam.ta.reportportal.entity.integration.IntegrationType;
import com.epam.ta.reportportal.entity.integration.IntegrationTypeDetails;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

/**
 * Starts and stops the plugin as ReportPortal does.
 */
class TelegramPluginExtensionTest {

  private static EmbeddedPostgres postgres;
  private static JdbcTemplate database;

  /** How many transactions the plugin has asked for: one for a finished launch, in a thread of its own. */
  private final AtomicInteger transactions = new AtomicInteger();
  private final List<Object> saved = new ArrayList<>();

  @BeforeAll
  static void start() throws IOException {
    postgres = EmbeddedPostgres.start();
    database = new JdbcTemplate(postgres.getPostgresDatabase());
  }

  @AfterAll
  static void stop() throws IOException {
    postgres.close();
  }

  /**
   * The tables are as in ReportPortal, where a name of an attribute is not unique.
   */
  @BeforeEach
  void createTables() {
    database.execute("""
        DROP TABLE IF EXISTS project_attribute, attribute, project;
        CREATE TABLE project (id BIGINT PRIMARY KEY);
        CREATE TABLE attribute (id BIGSERIAL PRIMARY KEY, name VARCHAR(256));
        CREATE TABLE project_attribute (
          attribute_id BIGINT REFERENCES attribute (id), value VARCHAR(256) NOT NULL,
          project_id BIGINT REFERENCES project (id), PRIMARY KEY (attribute_id, project_id),
          CONSTRAINT unique_attribute_per_project UNIQUE (attribute_id, project_id));
        INSERT INTO project SELECT generate_series(1, 50)""");
  }

  @Test
  void addsSwitchToProjectsThatLackIt() {
    try (AnnotationConfigApplicationContext context = context()) {
      create(context);
      assertEquals(Map.of("true", 50L), countSwitches());

      database.update("UPDATE project_attribute SET value = 'false' WHERE project_id = 1");
      database.update("INSERT INTO project VALUES (51)");
      create(context);
      assertEquals(Map.of("true", 50L, "false", 1L), countSwitches());
    }
  }

  @Test
  void startsOnSeveralServersAtOnce() throws Exception {
    int servers = 6;
    ExecutorService threads = Executors.newFixedThreadPool(servers);
    try (AnnotationConfigApplicationContext context = context()) {
      for (int round = 0; round < 10; round++) {
        database.execute("TRUNCATE project_attribute, attribute");
        CountDownLatch ready = new CountDownLatch(servers);
        List<Future<?>> starts = new ArrayList<>();
        for (int server = 0; server < servers; server++) {
          starts.add(threads.submit(() -> {
            ready.countDown();
            ready.await();
            return create(context);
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
    try (AnnotationConfigApplicationContext context = context()) {
      database.execute("ALTER TABLE attribute RENAME TO hidden");
      assertThrows(BeanCreationException.class, () -> create(context));
      database.execute("ALTER TABLE hidden RENAME TO attribute");
      create(context);

      context.publishEvent(new LaunchFinishedPluginEvent(1L, 1L, ""));
      assertEquals(1, countTransactions());
    }
  }

  @Test
  void savesWhatIsShownAboutItOnceItIsLoaded() {
    try (AnnotationConfigApplicationContext context = context()) {
      create(context);
      context.publishEvent(new PluginEvent("telegram", "unload"));
      context.publishEvent(new PluginEvent("slack", "load"));
      assertEquals(List.of(), saved);
      context.publishEvent(new PluginEvent("telegram", "load"));
      assertEquals(1, saved.size());
      assertEquals("main.js", ((Map<?, ?>) ((IntegrationType) saved.get(0)).getDetails().getDetails()
          .get("binaryData")).get("main"));
    }
  }

  @Test
  void hearsNothingAfterItIsStopped() throws InterruptedException {
    try (AnnotationConfigApplicationContext context = context()) {
      TelegramPluginExtension extension = create(context);
      extension.destroy();
      context.publishEvent(new LaunchFinishedPluginEvent(1L, 1L, ""));
      context.publishEvent(new PluginEvent("telegram", "load"));
      assertEquals(0, countTransactions());
      assertEquals(List.of(), saved);
      assertNull(extension.getIntegrationCommand("any"));
    }
  }

  /**
   * Waits a little for the threads of the plugin.
   */
  private int countTransactions() throws InterruptedException {
    for (int time = 0; time < 100 && transactions.get() == 0; time++) {
      Thread.sleep(5);
    }
    Thread.sleep(50);
    return transactions.get();
  }

  private static Map<String, Long> countSwitches() {
    Map<String, Long> counts = new HashMap<>();
    database.query("SELECT p.value, count(*) AS total FROM project_attribute p JOIN attribute a ON a.id = p.attribute_id "
        + "WHERE a.name = 'notifications.telegram.enabled' GROUP BY 1", row -> {
          counts.put(row.getString("value"), row.getLong("total"));
        });
    return counts;
  }

  /**
   * As ReportPortalExtensionFactory does.
   */
  private static TelegramPluginExtension create(AnnotationConfigApplicationContext context) {
    TelegramPluginExtension extension = new TelegramPluginExtension(
        Map.of(IntegrationTypeProperties.RESOURCES_DIRECTORY.getAttribute(), "src/main/resources"));
    context.getAutowireCapableBeanFactory().autowireBean(extension);
    context.getAutowireCapableBeanFactory().initializeBean(extension, "telegram");
    return extension;
  }

  private AnnotationConfigApplicationContext context() {
    IntegrationType type = new IntegrationType();
    type.setDetails(new IntegrationTypeDetails());
    type.getDetails().setDetails(new HashMap<>());
    AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
    ConfigurableListableBeanFactory beans = context.getBeanFactory();
    beans.registerSingleton("dataSource", postgres.getPostgresDatabase());
    beans.registerSingleton("launchRepository", stub(LaunchRepository.class, null));
    beans.registerSingleton("projectRepository", stub(ProjectRepository.class, null));
    beans.registerSingleton("testItemRepository", stub(TestItemRepository.class, null));
    beans.registerSingleton("userRepository", stub(UserRepository.class, null));
    beans.registerSingleton("integrationTypeRepository", stub(IntegrationTypeRepository.class, type));
    beans.registerSingleton("transactionManager", new PlatformTransactionManager() {
      @Override
      public SimpleTransactionStatus getTransaction(TransactionDefinition definition) {
        transactions.incrementAndGet();
        return new SimpleTransactionStatus();
      }

      @Override
      public void commit(TransactionStatus status) {
      }

      @Override
      public void rollback(TransactionStatus status) {
      }
    });
    context.refresh();
    return context;
  }

  @SuppressWarnings("unchecked")
  private <T> T stub(Class<T> type, Object found) {
    return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, arguments) ->
        switch (method.getName()) {
          case "findByName", "findById" -> Optional.ofNullable(found);
          case "save" -> saved.add(arguments[0]) ? arguments[0] : null;
          case "hashCode" -> System.identityHashCode(proxy);
          case "equals" -> proxy == arguments[0];
          case "toString" -> type.getSimpleName();
          default -> null;
        });
  }
}
