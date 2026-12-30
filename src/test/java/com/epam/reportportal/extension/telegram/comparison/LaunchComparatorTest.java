package com.epam.reportportal.extension.telegram.comparison;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.DatabaseFixture;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison.FailedTest;
import com.epam.ta.reportportal.entity.launch.Launch;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class LaunchComparatorTest extends DatabaseFixture {

  private static final Map<String, String> LINUX = Map.of("platform", "linux", "version", "10.0.5");
  private static final List<String> ATTRIBUTES = List.of("platform", "provider", "version?");

  @BeforeAll
  static void createTables() {
    createTablesOfLaunches();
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

  /**
   * The message shows the last of the two failures.
   */
  @Test
  void countsRepeatedNewFailureOnce() {
    launch(1, "Desktop", "PASSED", LINUX);
    launch(2, "Desktop", "FAILED", LINUX);
    test(2, "repeated", "FAILED");
    long last = test(2, "repeated", "FAILED");
    test(2, "repeated", "PASSED");
    long another = test(2, "another", "FAILED");

    assertEquals(List.of(new FailedTest("another", "7." + another), new FailedTest("repeated", "7." + last)),
        compare(2).newFailed());
  }

  /**
   * Tests with the same name may have different parameters or suites. Tests without a unique id are all different.
   */
  @Test
  void tellsTestsOfOneNameApart() {
    launch(1, "Desktop", "PASSED", LINUX);
    launch(2, "Desktop", "FAILED", LINUX);
    for (String uniqueId : new String[]{"auto:docx", "auto:xlsx", null}) {
      setUniqueId(test(2, "opens", "FAILED"), uniqueId);
    }
    long without = test(2, "opens", "FAILED");
    setUniqueId(without, null);
    setUniqueId(test(2, "opens", "FAILED"), String.valueOf(without));
    assertEquals(5, compare(2).newFailed().size());
  }

  private static void setUniqueId(long test, String uniqueId) {
    database.update("UPDATE test_item SET unique_id = ? WHERE item_id = ?", uniqueId, test);
  }

  /**
   * Only the last retry of a test belongs to the launch: ReportPortal removes the launch from the earlier ones.
   */
  @Test
  void countsOnlyLastTry() {
    launch(1, "Desktop", "FAILED", LINUX);
    launch(2, "Desktop", "FAILED", LINUX);
    test(1, "passed at last", "PASSED");
    retried(1, "passed at last");
    long failed = test(2, "passed at last", "FAILED");
    test(1, "fixed at last", "FAILED");
    test(2, "fixed at last", "PASSED");
    retried(2, "fixed at last");

    LaunchComparison comparison = compare(2);
    assertEquals(List.of(new FailedTest("passed at last", "7." + failed)), comparison.newFailed());
    assertEquals(1, comparison.fixed());
  }

  private static void retried(long launchId, String name) {
    database.update("UPDATE test_item SET launch_id = NULL WHERE item_id = ?", test(launchId, name, "FAILED"));
  }

  /**
   * Creates the same index as ReportPortal has.
   */
  @Test
  void comparesLargeLaunches() {
    database.execute("CREATE INDEX IF NOT EXISTS test_item_unique_id_launch_id_idx ON test_item (unique_id, launch_id)");
    launch(1, "Desktop", "FAILED", LINUX);
    launch(2, "Desktop", "FAILED", LINUX);
    database.update("INSERT INTO test_item (name, unique_id, launch_id) SELECT 'test ' || n, 'auto:' || n, launch "
        + "FROM generate_series(1, 20000) n, generate_series(1, 2) launch");
    database.update("INSERT INTO test_item_results SELECT item_id, (CASE WHEN (substr(unique_id, 6)::int + launch_id) % 2 "
        + "= 0 THEN 'FAILED' ELSE 'PASSED' END)::status_enum FROM test_item");

    LaunchComparison comparison = compare(2);
    assertEquals(10_000, comparison.newFailed().size());
    assertEquals(10_000, comparison.fixed());
  }

  @Test
  void choosesLatestFinishedLaunchOfSameKind() {
    launch(1, "Desktop", "FAILED", LINUX);
    launch(2, "Desktop", "PASSED", LINUX);
    launch(3, "Desktop", "FAILED", Map.of("platform", "windows", "version", "10.0.5"));
    launch(4, "Mobile", "FAILED", LINUX);
    launch(5, "Desktop", "STOPPED", LINUX);
    launch(6, "Desktop", "IN_PROGRESS", LINUX);
    launch(7, "Desktop", "FAILED", Map.of("platform", "linux", "version", "10.0.5", "provider", "aws"));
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
    DataSource shared = source;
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

  /**
   * The query holds a connection of ReportPortal, so its time is limited. A lock of the table stands for a slow query here.
   */
  @Test
  void doesNotHoldDatabaseForLong() {
    launch(1, "Desktop", "FAILED", LINUX);
    LaunchComparator impatient = new LaunchComparator(source, id -> Optional.of(new Launch(id)), 1);
    new TransactionTemplate(new DataSourceTransactionManager(source)).executeWithoutResult(status -> {
      new JdbcTemplate(source).execute("LOCK TABLE launch");
      assertTimeoutPreemptively(Duration.ofSeconds(20),
          () -> assertThrows(QueryTimeoutException.class, () -> impatient.compare(1L, ATTRIBUTES)));
    });
  }

  @Test
  void hasNothingToCompareFirstLaunchWith() {
    launch(1, "Desktop", "FAILED", LINUX);

    assertTrue(comparator().compare(1L, ATTRIBUTES).isEmpty());
  }

  private static LaunchComparator comparator() {
    return new LaunchComparator(source, id -> Optional.of(new Launch(id)));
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
