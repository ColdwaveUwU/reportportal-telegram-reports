package com.epam.reportportal.extension.telegram.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.epam.reportportal.extension.telegram.ManualExecutor;
import com.epam.reportportal.extension.telegram.TestDatabase;
import com.epam.reportportal.extension.telegram.analysis.AnalysisWaiter.Waiting;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

class AnalysisWaiterTest {

  private static final Duration POLL = Duration.ofSeconds(15);
  private static final int TO_INVESTIGATE = 1;
  private static final int PRODUCT_BUG = 2;

  private static EmbeddedPostgres postgres;
  private static JdbcTemplate database;

  private final ManualExecutor executor = new ManualExecutor();
  private final AnalysisWaiter waiter = new AnalysisWaiter(postgres.getPostgresDatabase(), executor, POLL,
      executor::getTime);
  private final List<String> done = new ArrayList<>();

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
  void createLaunch() {
    database.execute("TRUNCATE launch, test_item, test_item_results, issue CASCADE");
    database.update("INSERT INTO launch VALUES (1, 1, 'Desktop', 1, now(), 'DEFAULT', 'FAILED')");
  }

  @Test
  void runsAtOnceWhenNothingIsToInvestigate() {
    failedTest(1, PRODUCT_BUG);
    failedTest(2, TO_INVESTIGATE);
    database.update("UPDATE issue SET ignore_analyzer = TRUE WHERE issue_id = 2");
    wait("done", 3, 30);
    assertDone(0, "done");
  }

  @Test
  void waitsWhileMarksChangeAndRunsWhenTheyStop() {
    failedTest(1, TO_INVESTIGATE);
    failedTest(2, TO_INVESTIGATE);
    failedTest(3, TO_INVESTIGATE);
    wait("done", 3, 30);
    for (int test = 1; test <= 2; test++) {
      assertDone(2);
      database.update("UPDATE issue SET issue_type = ?, auto_analyzed = TRUE WHERE issue_id = ?", PRODUCT_BUG, test);
    }
    assertDone(3);
    assertDone(1, "done");
  }

  @Test
  void runsAsSoonAsLastTestIsMarked() {
    failedTest(1, TO_INVESTIGATE);
    wait("done", 3, 30);
    assertDone(1);
    database.update("UPDATE issue SET issue_type = ?", PRODUCT_BUG);
    assertDone(1, "done");
    assertDone(60, "done");
  }

  @Test
  void runsAtLimitAndWithoutDatabase() {
    failedTest(1, TO_INVESTIGATE);
    wait("done", 60, 5);
    assertDone(4);
    assertDone(1, "done");

    PGSimpleDataSource unreachable = new PGSimpleDataSource();
    unreachable.setPortNumbers(new int[]{1});
    new AnalysisWaiter(unreachable, executor, POLL, executor::getTime)
        .runAfterAnalysis(1L, Map.of(waiting(3, 30), () -> done.add("without database")));
    assertDone(0, "done", "without database");
  }

  @Test
  void doesNotWaitForZeroTime() {
    failedTest(1, TO_INVESTIGATE);
    wait("done", 0, 30);
    assertDone(0, "done");
  }

  @Test
  void waitsOnceForLaunchThatIsFinishedAnew() {
    failedTest(1, TO_INVESTIGATE);
    waiter.runAfterAnalysis(1L, Map.of(waiting(3, 30), () -> done.add("first"), waiting(0, 0), () -> done.add("at once"),
        waiting(5, 30), () -> done.add("first, later")));
    waiter.runAfterAnalysis(2L, Map.of(waiting(0, 0), () -> done.add("another launch")));
    assertDone(2, "at once", "another launch");
    wait("second", 3, 30);
    assertDone(2, "at once", "another launch");
    assertDone(60, "at once", "another launch", "second");
  }

  @Test
  void forgetsLaunchWithNothingToSend() {
    failedTest(1, TO_INVESTIGATE);
    wait("first", 3, 30);
    waiter.runAfterAnalysis(1L, Map.of());
    assertDone(60);
  }

  @Test
  void runsNothingAfterItIsClosed() {
    failedTest(1, TO_INVESTIGATE);
    wait("before", 3, 30);
    assertDone(1);
    waiter.close();
    wait("after", 0, 0);
    assertDone(60);
  }

  private void wait(String name, int quiet, int limit) {
    waiter.runAfterAnalysis(1L, Map.of(waiting(quiet, limit), () -> done.add(name)));
  }

  /**
   * @param expected what is done after so many minutes more, in any order
   */
  private void assertDone(int minutes, String... expected) {
    executor.advance(Duration.ofMinutes(minutes));
    assertEquals(Stream.of(expected).sorted().toList(), done.stream().sorted().toList());
  }

  private static Waiting waiting(int quiet, int limit) {
    return new Waiting(Duration.ofMinutes(quiet), Duration.ofMinutes(limit));
  }

  private static void failedTest(int id, int issueType) {
    database.update("INSERT INTO test_item (item_id, launch_id) VALUES (?, 1)", id);
    database.update("INSERT INTO test_item_results VALUES (?, 'FAILED')", id);
    database.update("INSERT INTO issue (issue_id, issue_type) VALUES (?, ?)", id, issueType);
  }
}
