package com.epam.reportportal.extension.telegram.analysis;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.analysis.AnalysisWaiter.Waiting;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

class AnalysisWaiterTest {

  private static final int TO_INVESTIGATE = 1;
  private static final int PRODUCT_BUG = 2;

  private static EmbeddedPostgres postgres;
  private static JdbcTemplate database;
  private static ScheduledExecutorService executor;

  private final CountDownLatch done = new CountDownLatch(1);

  @BeforeAll
  static void start() throws IOException {
    postgres = EmbeddedPostgres.start();
    new ResourceDatabasePopulator(new ClassPathResource("schema.sql")).execute(postgres.getPostgresDatabase());
    database = new JdbcTemplate(postgres.getPostgresDatabase());
    executor = Executors.newSingleThreadScheduledExecutor();
  }

  @AfterAll
  static void stop() throws IOException {
    executor.shutdownNow();
    postgres.close();
  }

  @BeforeEach
  void createLaunch() {
    database.execute("TRUNCATE launch, test_item, test_item_results, issue CASCADE");
    database.update("INSERT INTO launch VALUES (1, 1, 'Desktop', 1, now(), 'DEFAULT', 'FAILED')");
  }

  @Test
  void runsAtOnceWhenNothingIsToInvestigate() throws InterruptedException {
    failedTest(1, PRODUCT_BUG);
    failedTest(2, TO_INVESTIGATE);
    database.update("UPDATE issue SET ignore_analyzer = TRUE WHERE issue_id = 2");

    waiter().runAfterAnalysis(1L, waiting(60_000, 60_000), done::countDown);

    assertTrue(done.await(2, TimeUnit.SECONDS));
  }

  @Test
  void waitsWhileMarksChangeAndRunsWhenTheyStop() throws InterruptedException {
    failedTest(1, TO_INVESTIGATE);
    failedTest(2, TO_INVESTIGATE);
    failedTest(3, TO_INVESTIGATE);
    waiter().runAfterAnalysis(1L, waiting(800, 60_000), done::countDown);

    for (int test = 1; test <= 2; test++) {
      assertFalse(done.await(500, TimeUnit.MILLISECONDS));
      database.update("UPDATE issue SET issue_type = ?, auto_analyzed = TRUE WHERE issue_id = ?", PRODUCT_BUG, test);
    }
    assertFalse(done.await(500, TimeUnit.MILLISECONDS));
    assertTrue(done.await(3, TimeUnit.SECONDS));
  }

  @Test
  void runsAsSoonAsLastTestIsMarked() throws InterruptedException {
    failedTest(1, TO_INVESTIGATE);
    waiter().runAfterAnalysis(1L, waiting(60_000, 60_000), done::countDown);

    assertFalse(done.await(300, TimeUnit.MILLISECONDS));
    database.update("UPDATE issue SET issue_type = ?", PRODUCT_BUG);
    assertTrue(done.await(2, TimeUnit.SECONDS));
  }

  @Test
  void runsAtLimitAndWithoutDatabase() throws InterruptedException {
    failedTest(1, TO_INVESTIGATE);
    waiter().runAfterAnalysis(1L, waiting(60_000, 400), done::countDown);
    assertFalse(done.await(200, TimeUnit.MILLISECONDS));
    assertTrue(done.await(3, TimeUnit.SECONDS));

    CountDownLatch withoutDatabase = new CountDownLatch(1);
    PGSimpleDataSource unreachable = new PGSimpleDataSource();
    unreachable.setPortNumbers(new int[]{1});
    new AnalysisWaiter(unreachable, executor, Duration.ofMillis(50))
        .runAfterAnalysis(1L, waiting(60_000, 60_000), withoutDatabase::countDown);
    assertTrue(withoutDatabase.await(5, TimeUnit.SECONDS));
  }

  @Test
  void doesNotWaitForZeroTime() throws InterruptedException {
    failedTest(1, TO_INVESTIGATE);
    waiter().runAfterAnalysis(1L, waiting(0, 60_000), done::countDown);

    assertTrue(done.await(2, TimeUnit.SECONDS));
  }

  private static AnalysisWaiter waiter() {
    return new AnalysisWaiter(postgres.getPostgresDatabase(), executor, Duration.ofMillis(50));
  }

  private static Waiting waiting(long quiet, long limit) {
    return new Waiting(Duration.ofMillis(quiet), Duration.ofMillis(limit));
  }

  private static void failedTest(int id, int issueType) {
    database.update("INSERT INTO test_item (item_id, launch_id) VALUES (?, 1)", id);
    database.update("INSERT INTO test_item_results VALUES (?, 'FAILED')", id);
    database.update("INSERT INTO issue (issue_id, issue_type) VALUES (?, ?)", id, issueType);
  }
}
