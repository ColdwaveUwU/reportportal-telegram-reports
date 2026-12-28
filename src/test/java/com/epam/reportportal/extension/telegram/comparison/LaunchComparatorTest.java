package com.epam.reportportal.extension.telegram.comparison;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.TestDatabase;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison.FailedTest;
import com.epam.ta.reportportal.entity.launch.Launch;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.transaction.support.TransactionTemplate;

class LaunchComparatorTest {

  private static final Map<String, String> LINUX = Map.of("platform", "linux", "version", "10.0.5");
  private static final List<String> ATTRIBUTES = List.of("platform", "provider", "version?");

  private static EmbeddedPostgres postgres;
  private static JdbcTemplate database;

  @BeforeAll
  static void start() throws IOException {
    postgres = TestDatabase.start();
    new ResourceDatabasePopulator(new ClassPathResource("schema.sql")).execute(postgres.getPostgresDatabase());
    database = new JdbcTemplate(postgres.getPostgresDatabase());
  }

  @AfterAll
  static void stop() throws IOException {
    postgres.close();
  }

  @BeforeEach
  void clear() {
    database.execute("TRUNCATE launch, test_item, test_item_results, item_attribute RESTART IDENTITY CASCADE");
  }

  @Test
  void findsNewAndFixedTests() {
    launch(1, "Desktop", "FAILED", LINUX);
    launch(2, "Desktop", "FAILED", LINUX);
    test(1, "known", "FAILED");
    test(2, "known", "FAILED");
    test(1, "fixed", "FAILED");
    test(2, "fixed", "PASSED");
    test(1, "fixed after interruption", "INTERRUPTED");
    test(2, "fixed after interruption", "PASSED");
    test(1, "removed", "FAILED");
    test(1, "skipped now", "FAILED");
    test(2, "skipped now", "SKIPPED");
    test(1, "broken", "PASSED");
    long broken = test(2, "broken", "FAILED");
    long added = test(2, "added", "INTERRUPTED");
    test(1, "passes", "PASSED");
    test(2, "passes", "PASSED");

    LaunchComparison comparison = compare(2);

    assertEquals(1, comparison.previous().getId());
    assertEquals(List.of(new FailedTest("added", "7." + added), new FailedTest("broken", "7." + broken)),
        comparison.newFailed());
    assertEquals(2, comparison.fixed());
  }

  @Test
  void ignoresSuitesAndNestedSteps() {
    launch(1, "Desktop", "PASSED", LINUX);
    launch(2, "Desktop", "FAILED", LINUX);
    long suite = test(2, "suite", "FAILED");
    long step = test(2, "nested step", "FAILED");
    database.update("UPDATE test_item SET has_children = TRUE WHERE item_id = ?", suite);
    database.update("UPDATE test_item SET has_stats = FALSE WHERE item_id = ?", step);

    assertEquals(List.of(), compare(2).newFailed());
  }

  @Test
  void countsRepeatedTestOnce() {
    launch(1, "Desktop", "FAILED", LINUX);
    launch(2, "Desktop", "FAILED", LINUX);
    test(1, "repeated", "FAILED");
    test(1, "repeated", "FAILED");
    test(2, "repeated", "PASSED");
    test(2, "repeated", "PASSED");
    test(1, "half fixed", "FAILED");
    test(2, "half fixed", "PASSED");
    test(2, "half fixed", "FAILED");

    LaunchComparison comparison = compare(2);
    assertEquals(1, comparison.fixed());
    assertEquals(List.of(), comparison.newFailed());
  }

  @Test
  void choosesLatestFinishedLaunchOfSameKind() {
    launch(1, "Desktop", "FAILED", LINUX);
    launch(2, "Desktop", "PASSED", LINUX);
    launch(3, "Desktop", "FAILED", Map.of("platform", "windows", "version", "10.0.5"));
    launch(4, "Mobile", "FAILED", LINUX);
    launch(5, "Desktop", "STOPPED", LINUX);
    launch(6, "Desktop", "IN_PROGRESS", LINUX);
    launch(7, "Desktop", "FAILED", Map.of("platform", "linux", "version", "10.0.5", "provider", "ncoc"));
    launch(8, "Desktop", "FAILED", LINUX);
    database.update("UPDATE launch SET mode = 'DEBUG' WHERE id = 8");
    launch(9, "Desktop", "FAILED", LINUX);
    database.update("UPDATE launch SET project_id = 2 WHERE id = 9");
    launch(10, "Desktop", "FAILED", LINUX);
    launch(11, "Desktop", "FAILED", LINUX);

    assertEquals(2, compare(10).previous().getId());
  }

  @Test
  void prefersSameValueOfOptionalAttributeAndFallsBackToAnother() {
    launch(1, "Desktop", "FAILED", LINUX);
    launch(2, "Desktop", "FAILED", Map.of("platform", "linux", "version", "10.0.2"));
    launch(3, "Desktop", "FAILED", LINUX);
    launch(4, "Desktop", "FAILED", Map.of("platform", "linux", "version", "10.1.0"));

    assertEquals(1, compare(3).previous().getId());
    assertEquals(3, compare(4).previous().getId());
  }

  @Test
  void comparesByAttributesOfRule() {
    launch(1, "Desktop", "FAILED", Map.of("suite", "smoke", "it's", "a 'quoted' key"));
    launch(2, "Desktop", "FAILED", Map.of("suite", "full"));
    launch(3, "Desktop", "FAILED", Map.of("suite", "smoke", "it's", "a 'quoted' key"));

    assertEquals(1, compare(3, "suite").previous().getId());
    assertEquals(1, compare(3, "it's").previous().getId());
    assertEquals(1, compare(3, "suite?").previous().getId());
    assertEquals(2, compare(3).previous().getId());
    assertEquals(2, compare(3, new String[0]).previous().getId());
  }

  @Test
  void prefersEveryOptionalAttributeByItselfAndFirstOneMost() {
    launch(1, "Desktop", "FAILED", Map.of("platform", "linux", "version", "1.0.1"));
    launch(2, "Desktop", "FAILED", Map.of("platform", "windows", "version", "1.0.2"));
    launch(3, "Desktop", "FAILED", Map.of("platform", "windows", "version", "1.0.1"));
    launch(4, "Desktop", "FAILED", Map.of("platform", "linux", "version", "1.0.2"));

    assertEquals(1, compare(4, "platform?", "version?").previous().getId());
    assertEquals(2, compare(4, "version?", "platform?").previous().getId());
  }

  @Test
  void failureLeavesTransactionUsable() {
    launch(1, "Desktop", "FAILED", LINUX);
    launch(2, "Desktop", "FAILED", LINUX);
    DataSource shared = postgres.getPostgresDatabase();
    JdbcTemplate sameTransaction = new JdbcTemplate(shared);
    LaunchComparator broken = new LaunchComparator(shared, id -> {
      sameTransaction.execute("SELECT * FROM nowhere");
      return Optional.empty();
    });

    new TransactionTemplate(new DataSourceTransactionManager(shared)).executeWithoutResult(status -> {
      assertThrows(DataAccessException.class, () -> broken.compare(2L, ATTRIBUTES));
      assertEquals(2, sameTransaction.queryForObject("SELECT count(*) FROM launch", Integer.class));
    });
  }

  @Test
  void hasNothingToCompareFirstLaunchWith() {
    launch(1, "Desktop", "FAILED", LINUX);

    assertTrue(comparator().compare(1L, ATTRIBUTES).isEmpty());
  }

  private static LaunchComparator comparator() {
    return new LaunchComparator(postgres.getPostgresDatabase(), id -> Optional.of(new Launch(id)));
  }

  private static LaunchComparison compare(long launchId) {
    return comparator().compare(launchId, ATTRIBUTES).orElseThrow();
  }

  private static LaunchComparison compare(long launchId, String... attributes) {
    return comparator().compare(launchId, List.of(attributes)).orElseThrow();
  }

  private static void launch(long id, String name, String status, Map<String, String> attributes) {
    database.update("INSERT INTO launch (id, project_id, name, number, start_time, mode, status) "
            + "VALUES (?, 1, ?, ?, TIMESTAMP '2026-12-01' + make_interval(hours => ?), 'DEFAULT', ?::status_enum)",
        id, name, 100 + id, (int) id, status);
    attributes.forEach((key, value) -> database.update(
        "INSERT INTO item_attribute (key, value, launch_id) VALUES (?, ?, ?)", key, value, id));
  }

  private static long test(long launchId, String name, String status) {
    Long id = database.queryForObject(
        "INSERT INTO test_item (name, unique_id, launch_id) VALUES (?, ?, ?) RETURNING item_id", Long.class, name,
        "auto:" + name, launchId);
    database.update("UPDATE test_item SET path = text2ltree('7.' || item_id) WHERE item_id = ?", id);
    database.update("INSERT INTO test_item_results (result_id, status) VALUES (?, ?::status_enum)", id, status);
    return id;
  }
}
