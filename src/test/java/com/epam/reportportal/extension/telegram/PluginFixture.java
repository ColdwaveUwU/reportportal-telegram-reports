package com.epam.reportportal.extension.telegram;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.common.IntegrationTypeProperties;
import com.epam.ta.reportportal.dao.IntegrationTypeRepository;
import com.epam.ta.reportportal.dao.LaunchRepository;
import com.epam.ta.reportportal.dao.ProjectRepository;
import com.epam.ta.reportportal.dao.TestItemRepository;
import com.epam.ta.reportportal.dao.UserRepository;
import com.epam.ta.reportportal.entity.integration.IntegrationType;
import com.epam.ta.reportportal.entity.integration.IntegrationTypeDetails;
import jakarta.persistence.EntityManagerFactory;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.core.env.MapPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

/**
 * Starts and stops the whole plugin as ReportPortal does.
 */
abstract class PluginFixture extends DatabaseFixture {

  /** The number of transactions the plugin has started. */
  final AtomicInteger transactions = new AtomicInteger();
  final List<Object> saved = new ArrayList<>();
  final Map<String, Object> properties = new HashMap<>();

  /** The beans of ReportPortal by their names. A test may replace them. */
  final Map<String, Object> beans = createBeans();

  /**
   * A started plugin with its application context.
   */
  record Plugin(AnnotationConfigApplicationContext context, TelegramPluginExtension extension) implements AutoCloseable {

    @Override
    public void close() {
      context.close();
    }
  }

  /**
   * Creates the tables as in ReportPortal. There the name of an attribute is not unique.
   */
  @BeforeEach
  void createTables() {
    database.execute("""
        DROP TABLE IF EXISTS telegram_message, project_attribute, attribute, sender_case, project;
        CREATE TABLE project (id BIGINT PRIMARY KEY);
        CREATE TABLE attribute (id BIGSERIAL PRIMARY KEY, name VARCHAR(256));
        CREATE TABLE project_attribute (
          attribute_id BIGINT REFERENCES attribute (id), value VARCHAR(256) NOT NULL,
          project_id BIGINT REFERENCES project (id), PRIMARY KEY (attribute_id, project_id),
          CONSTRAINT unique_attribute_per_project UNIQUE (attribute_id, project_id));
        CREATE TABLE sender_case (id BIGINT PRIMARY KEY, project_id BIGINT REFERENCES project (id), rule_type VARCHAR(55),
          rule_details JSONB);
        INSERT INTO project SELECT generate_series(1, 50)""");
  }

  private Map<String, Object> createBeans() {
    IntegrationType type = new IntegrationType();
    type.setDetails(new IntegrationTypeDetails());
    type.getDetails().setDetails(new HashMap<>());
    return new HashMap<>(Map.of("launchRepository", stub(LaunchRepository.class, null),
        "projectRepository", stub(ProjectRepository.class, null), "testItemRepository", stub(TestItemRepository.class, null),
        "userRepository", stub(UserRepository.class, null), "entityManagerFactory", stub(EntityManagerFactory.class, null),
        "strongEncryptor", TestSecrets.createEncryptor("the key of ReportPortal"), "integrationTypeRepository",
        stub(IntegrationTypeRepository.class, type), "transactionManager", new CountedTransactions()));
  }

  private <T> T stub(Class<T> type, Object found) {
    return TestRepositories.repository(type, (method, arguments) -> switch (method) {
      case "findByName", "findById" -> Optional.ofNullable(found);
      case "save" -> saved.add(arguments[0]) ? arguments[0] : null;
      default -> null;
    });
  }

  private class CountedTransactions implements PlatformTransactionManager {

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
  }

  AnnotationConfigApplicationContext createContext() {
    AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
    context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test", properties));
    beans.putIfAbsent("dataSource", source);
    beans.forEach(context.getBeanFactory()::registerSingleton);
    context.refresh();
    return context;
  }

  /**
   * Starts the extension as {@code ReportPortalExtensionFactory} does.
   */
  static TelegramPluginExtension start(AnnotationConfigApplicationContext context) {
    TelegramPluginExtension extension = createExtension();
    context.getAutowireCapableBeanFactory().autowireBean(extension);
    context.getAutowireCapableBeanFactory().initializeBean(extension, "telegram");
    context.addApplicationListener((ApplicationListener<ContextClosedEvent>) event -> extension.destroy());
    return extension;
  }

  static TelegramPluginExtension createExtension() {
    return new TelegramPluginExtension(
        Map.of(IntegrationTypeProperties.RESOURCES_DIRECTORY.getAttribute(), "src/main/resources"));
  }

  Plugin start() {
    AnnotationConfigApplicationContext context = createContext();
    return new Plugin(context, start(context));
  }

  /**
   * Finds the threads of the plugin by their names. All of them must be daemons, otherwise ReportPortal could not stop.
   */
  static Set<String> findThreads() {
    List<Thread> threads = Thread.getAllStackTraces().keySet().stream()
        .filter(thread -> thread.isAlive() && thread.getName().startsWith("telegram-plugin")).toList();
    assertTrue(threads.stream().allMatch(Thread::isDaemon), threads.toString());
    return threads.stream().map(Thread::getName).collect(Collectors.toSet());
  }

  static long countThreads(String name) {
    return Thread.getAllStackTraces().keySet().stream().filter(thread -> thread.getName().equals(name)).count();
  }
}
