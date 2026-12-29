package com.epam.reportportal.extension.telegram;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.time.Duration;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

/**
 * Starts PostgreSQL for the tests of one class.
 */
public abstract class DatabaseFixture {

  protected static EmbeddedPostgres postgres;
  protected static DataSource source;
  protected static JdbcTemplate database;

  /**
   * Longer than the usual limit: PostgreSQL starts slowly on a busy computer.
   */
  private static final Duration START_LIMIT = Duration.ofMinutes(1);

  @BeforeAll
  static void startPostgres() throws IOException {
    postgres = EmbeddedPostgres.builder().setPGStartupWait(START_LIMIT).start();
    source = postgres.getPostgresDatabase();
    database = new JdbcTemplate(source);
  }

  @AfterAll
  static void stopPostgres() throws IOException {
    postgres.close();
  }

  /**
   * Creates the tables of ReportPortal that have the launches and the tests.
   */
  protected static void createTablesOfLaunches() {
    new ResourceDatabasePopulator(new ClassPathResource("schema.sql")).execute(source);
  }
}
