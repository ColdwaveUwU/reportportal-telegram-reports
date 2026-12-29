package com.epam.reportportal.extension.telegram;

import static com.epam.reportportal.extension.telegram.TestRepositories.repository;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.epam.ta.reportportal.dao.LaunchRepository;
import com.epam.ta.reportportal.dao.ProjectRepository;
import com.epam.ta.reportportal.entity.launch.Launch;
import com.epam.ta.reportportal.entity.project.Project;
import com.epam.ta.reportportal.entity.project.ProjectRole;
import com.epam.ta.reportportal.entity.user.UserRole;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.orm.jpa.EntityManagerFactoryUtils;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Runs the commands as ReportPortal does: in a transaction of Hibernate with one session and one connection.
 */
class HibernateTest extends PluginFixture {

  private static final Map<String, Object> SENT = Map.of("sent", List.of("desktop"), "failed", Map.of());
  private static final int CONNECTION_TIMEOUT = 5000;

  private final HikariDataSource connection = new HikariDataSource();
  private final LocalContainerEntityManagerFactoryBean factory = new LocalContainerEntityManagerFactoryBean();
  private TelegramServer telegram;

  /**
   * Stands for a rule of ReportPortal. The details have no {@code equals}, so Hibernate considers every loaded rule changed
   * and writes it back.
   */
  @Entity(name = "ReadRule")
  @Table(name = "sender_case")
  static class ReadRule {

    @Id
    private Long id;
    @Column(name = "rule_type")
    @Convert(converter = DetailsConverter.class)
    private Details details;
  }

  static class Details {

    private final String text;

    Details(String text) {
      this.text = text;
    }
  }

  static class DetailsConverter implements AttributeConverter<Details, String> {

    @Override
    public String convertToDatabaseColumn(Details details) {
      return details.text;
    }

    @Override
    public Details convertToEntityAttribute(String text) {
      return new Details(text);
    }
  }

  @BeforeEach
  void startHibernate() throws IOException {
    database.execute("INSERT INTO sender_case VALUES (1, 1, 'telegram', '{}')");
    telegram = new TelegramServer();
    connection.setJdbcUrl(postgres.getJdbcUrl("postgres", "postgres"));
    connection.setMaximumPoolSize(1);
    connection.setConnectionTimeout(CONNECTION_TIMEOUT);
    factory.setDataSource(connection);
    factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
    factory.setManagedTypes(PersistenceManagedTypes.of(ReadRule.class.getName()));
    factory.setJpaPropertyMap(Map.of("hibernate.generate_statistics", true));
    factory.afterPropertiesSet();
    SecurityContextHolder.getContext().setAuthentication(
        new TestingAuthenticationToken(TestUsers.user(UserRole.USER, ProjectRole.PROJECT_MANAGER, 1L), ""));
  }

  @AfterEach
  void stopHibernate() throws IOException {
    SecurityContextHolder.clearContext();
    factory.destroy();
    connection.close();
    telegram.close();
  }

  /**
   * A user could change a rule while Telegram answers, and writing the old rule back would undo the change.
   */
  @Test
  void rulesAreNotWrittenBack() throws IOException {
    for (String command : Contract.read().getNames("commands")) {
      run(command);
      assertEquals(0, factory.getObject().unwrap(SessionFactory.class).getStatistics().getEntityUpdateCount(), command);
    }
    assertEquals(1, database.queryForObject("SELECT count(*) FROM telegram_message", Integer.class));
  }

  @Test
  void errorWithSentMessagesDoesNotSpoilTransactionOfReportPortal() {
    database.execute("CREATE TABLE telegram_message (launch_id BIGINT)");
    for (String command : List.of("sendReport", "sendReply")) {
      assertEquals(SENT, run(command));
    }
  }

  private Object run(String command) {
    EntityManagerFactory entities = factory.getObject();
    JpaTransactionManager transactionManager = new JpaTransactionManager(entities);
    beans.putAll(Map.of("dataSource", connection, "entityManagerFactory", entities, "transactionManager",
        transactionManager, "projectRepository", repository(ProjectRepository.class, id -> readProject(entities)),
        "launchRepository", repository(LaunchRepository.class, id -> readLaunch(entities, id))));
    properties.put("telegram.api.url", telegram.getUrl());
    try (Plugin plugin = start()) {
      return new TransactionTemplate(transactionManager).execute(status -> plugin.extension().getCommonCommand(command)
          .executeCommand(Map.of("projectId", 1L, "projectName", "demo", "launchId", 5)));
    }
  }

  /**
   * Reads the rules in the current session, as the repositories of ReportPortal do.
   */
  private static void readRules(EntityManagerFactory entities) {
    EntityManagerFactoryUtils.getTransactionalEntityManager(entities).createQuery("FROM ReadRule", ReadRule.class)
        .getResultList();
  }

  private static Launch readLaunch(EntityManagerFactory entities, long id) {
    readRules(entities);
    return TestLaunches.launch(id);
  }

  private static Project readProject(EntityManagerFactory entities) {
    readRules(entities);
    Project project = new Project(1L, "demo");
    project.setSenderCases(Set.of(TestRules.rule(1, "desktop", Map.of("apiKey", "1:key", "chatId", "-1", "triage", true,
        "messageTemplate", "{name}"))));
    return project;
  }
}
