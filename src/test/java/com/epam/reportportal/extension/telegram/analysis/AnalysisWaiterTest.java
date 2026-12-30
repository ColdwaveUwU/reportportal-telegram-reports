package com.epam.reportportal.extension.telegram.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.epam.reportportal.extension.telegram.DatabaseFixture;
import com.epam.reportportal.extension.telegram.ManualExecutor;
import com.epam.reportportal.extension.telegram.TestLog;
import com.epam.reportportal.extension.telegram.analysis.AnalysisMarks.Marks;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

class AnalysisWaiterTest extends DatabaseFixture {

  private static final Duration POLL = Duration.ofSeconds(15);
  private static final Runnable FOUND = () -> { };
  private static final Runnable LOST = () -> {
    throw new DataAccessResourceFailureException("no database");
  };
  private static final int TO_INVESTIGATE = 1;
  private static final int PRODUCT_BUG = 2;

  private final ManualExecutor executor = new ManualExecutor();
  /** Runs before the marks are read. */
  private Runnable look = FOUND;
  private final AnalysisWaiter waiter = new AnalysisWaiter(new AnalysisMarks(source) {
    @Override
    Marks read(Long launchId) {
      look.run();
      return super.read(launchId);
    }
  }, executor, POLL, executor::getTime, new StoppedLaunches());
  private final List<String> done = new ArrayList<>();

  @BeforeAll
  static void createTables() {
    createTablesOfLaunches();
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
  void runsAtLimit() {
    failedTest(1, TO_INVESTIGATE);
    wait("done", 60, 5);
    assertDone(4);
    assertDone(1, "done");
  }

  /**
   * Without the database the message could not be built either.
   */
  @Test
  void waitsForDatabaseThatIsLost() {
    failedTest(1, TO_INVESTIGATE);
    look = LOST;
    wait("done", 3, 30);
    assertDone(5);
    look = FOUND;
    assertDone(3);
    assertDone(1, "done");
  }

  @Test
  void goesOnAfterOneLookFails() {
    failedTest(1, TO_INVESTIGATE);
    wait("done", 3, 30);
    assertDone(1);
    look = LOST;
    executor.advance(POLL);
    look = FOUND;
    assertDone(1);
    database.update("UPDATE issue SET issue_type = ?", PRODUCT_BUG);
    assertDone(1, "done");
  }

  /**
   * Nothing can be marked while the database is down, so this time does not count.
   */
  @Test
  void doesNotTakeLostDatabaseForEndOfAnalysis() {
    failedTest(1, TO_INVESTIGATE);
    wait("done", 3, 30);
    assertDone(1);
    look = LOST;
    assertDone(10);
    look = FOUND;
    assertDone(1);
    assertDone(2, "done");
  }

  @Test
  void runsAtLimitWithoutDatabaseAndWarnsOnce() {
    look = LOST;
    try (TestLog log = new TestLog(AnalysisWaiter.class)) {
      wait("done", 3, 30);
      assertDone(29);
      assertDone(1, "done");
      assertEquals(List.of("The analysis of launch 1 cannot be seen now, it is looked at again every 15 s"),
          log.getMessages());
    }
  }

  @Test
  void tellsOfLaunchOnceHoweverManyWaitsItHas() {
    look = LOST;
    try (TestLog log = new TestLog(AnalysisWaiter.class, StoppedLaunches.class)) {
      waiter.runAfterAnalysis(1L, Map.of(waiting(3, 30), () -> { }, waiting(5, 30), () -> { }));
      assertDone(1);
      assertEquals(1, log.getMessages().size());
      waiter.close();
      assertEquals("The messages of launch 1 are not sent yet: the plugin is stopped", log.getMessages().get(1));
      assertEquals(2, log.getMessages().size());
    }
  }

  @Test
  void goesOnAfterErrorOfJava() {
    failedTest(1, PRODUCT_BUG);
    look = () -> {
      throw new NoClassDefFoundError("only this time");
    };
    wait("done", 3, 30);
    assertDone(1);
    look = FOUND;
    assertDone(1, "done");
  }

  @Test
  void saysNothingOfLaunchThatIsNotWaitedForAnyMore() {
    look = () -> {
      waiter.runAfterAnalysis(1L, Map.of());
      LOST.run();
    };
    try (TestLog log = new TestLog(AnalysisWaiter.class)) {
      wait("done", 3, 30);
      assertDone(60);
      assertEquals(List.of(), log.getMessages());
    }
  }

  /**
   * This time is too long for a number of nanoseconds.
   */
  @Test
  void waitsForAges() {
    Duration ages = Duration.ofSeconds(Long.MAX_VALUE);
    failedTest(1, TO_INVESTIGATE);
    try (TestLog log = new TestLog(AnalysisWaiter.class)) {
      waiter.runAfterAnalysis(1L, Map.of(new Waiting(ages, Duration.ofMinutes(30)), () -> done.add("at limit"),
          new Waiting(Duration.ofMinutes(3), ages), () -> done.add("after quiet")));
      assertDone(2);
      assertDone(27, "after quiet");
      assertDone(1, "after quiet", "at limit");
      assertEquals(List.of(), log.getMessages());
    }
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
   * @param expected the names of the finished actions in any order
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
