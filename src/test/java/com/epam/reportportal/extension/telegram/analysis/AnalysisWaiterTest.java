package com.epam.reportportal.extension.telegram.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.epam.reportportal.extension.telegram.DatabaseFixture;
import com.epam.reportportal.extension.telegram.ManualExecutor;
import com.epam.reportportal.extension.telegram.TestLog;
import com.epam.reportportal.extension.telegram.analysis.AnalysisMarks.Marks;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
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
    wait("done");
    assertDone(0, "done");
  }

  @Test
  void waitsWhileMarksChangeAndRunsWhenTheyStop() {
    failedTest(1, TO_INVESTIGATE);
    failedTest(2, TO_INVESTIGATE);
    failedTest(3, TO_INVESTIGATE);
    wait("done");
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
    wait("done");
    assertDone(1);
    database.update("UPDATE issue SET issue_type = ?", PRODUCT_BUG);
    assertDone(1, "done");
    assertDone(60, "done");
  }

  /**
   * The analysis goes on and on: every minute another defect changes.
   */
  @Test
  void runsAtLimit() {
    failedTest(1, TO_INVESTIGATE);
    failedTest(2, TO_INVESTIGATE);
    wait("done");
    for (int minute = 1; minute < 30; minute++) {
      assertDone(1);
      database.update("UPDATE issue SET issue_type = ? WHERE issue_id = 2", minute % 2 == 0 ? TO_INVESTIGATE : PRODUCT_BUG);
    }
    assertDone(1, "done");
  }

  /**
   * Without the database the message could not be built either.
   */
  @Test
  void waitsForDatabaseThatIsLost() {
    failedTest(1, TO_INVESTIGATE);
    look = LOST;
    wait("done");
    assertDone(5);
    look = FOUND;
    assertDone(3);
    assertDone(1, "done");
  }

  @Test
  void goesOnAfterOneLookFails() {
    failedTest(1, TO_INVESTIGATE);
    wait("done");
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
    wait("done");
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
      wait("done");
      assertDone(29);
      assertDone(1, "done");
      assertEquals(List.of("The analysis of launch 1 cannot be seen now, it is looked at again every 15 s"),
          log.getMessages());
    }
  }

  @Test
  void goesOnAfterErrorOfJava() {
    failedTest(1, PRODUCT_BUG);
    look = () -> {
      throw new NoClassDefFoundError("only this time");
    };
    wait("done");
    assertDone(1);
    look = FOUND;
    assertDone(1, "done");
  }

  @Test
  void saysNothingOfLaunchThatIsNotWaitedForAnyMore() {
    look = () -> {
      waiter.forget(1L);
      LOST.run();
    };
    try (TestLog log = new TestLog(AnalysisWaiter.class)) {
      wait("done");
      assertDone(60);
      assertEquals(List.of(), log.getMessages());
    }
  }

  @Test
  void waitsOnceForLaunchThatIsFinishedAnew() {
    failedTest(1, TO_INVESTIGATE);
    wait("first");
    waiter.runAfterAnalysis(2L, () -> done.add("another launch"));
    assertDone(2, "another launch");
    wait("second");
    assertDone(2, "another launch");
    assertDone(60, "another launch", "second");
  }

  @Test
  void forgetsLaunchWithNothingToSend() {
    failedTest(1, TO_INVESTIGATE);
    wait("first");
    waiter.forget(1L);
    assertDone(60);
  }

  @Test
  void runsNothingAfterItIsClosedAndNamesLaunchOnce() {
    failedTest(1, TO_INVESTIGATE);
    try (TestLog log = new TestLog(StoppedLaunches.class)) {
      wait("before");
      assertDone(1);
      waiter.close();
      wait("after");
      assertDone(60);
      assertEquals(List.of("The messages of launch 1 are not sent yet: the plugin is stopped"), log.getMessages());
    }
  }

  private void wait(String name) {
    waiter.runAfterAnalysis(1L, () -> done.add(name));
  }

  /**
   * @param expected the names of the finished actions in any order
   */
  private void assertDone(int minutes, String... expected) {
    executor.advance(Duration.ofMinutes(minutes));
    assertEquals(Stream.of(expected).sorted().toList(), done.stream().sorted().toList());
  }

  private static void failedTest(int id, int issueType) {
    database.update("INSERT INTO test_item (item_id, launch_id) VALUES (?, 1)", id);
    database.update("INSERT INTO test_item_results VALUES (?, 'FAILED')", id);
    database.update("INSERT INTO issue (issue_id, issue_type) VALUES (?, ?)", id, issueType);
  }
}
