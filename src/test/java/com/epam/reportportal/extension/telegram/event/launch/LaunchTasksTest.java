package com.epam.reportportal.extension.telegram.event.launch;

import static org.junit.jupiter.api.Assertions.assertEquals;

import ch.qos.logback.classic.Level;
import com.epam.reportportal.extension.telegram.ManualExecutor;
import com.epam.reportportal.extension.telegram.TestLog;
import com.epam.reportportal.extension.telegram.analysis.StoppedLaunches;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.InvalidDataAccessApiUsageException;

class LaunchTasksTest {

  private static final String LATER = "The database has failed, the messages of launch %d are to be sent later";
  private static final String GIVEN_UP = "The messages of launch %d are not sent: "
      + "the database has been failing for too long";
  private static final String FAILED = "Failed to process Telegram notification for launch %d";
  private static final String STOPPED = "The messages of launch %d are not sent yet: the plugin is stopped";

  private final ManualExecutor executor = new ManualExecutor();
  private final LaunchTasks tasks = new LaunchTasks(executor, executor::getTime, new StoppedLaunches());
  private final TestLog log = new TestLog(LaunchTasks.class, StoppedLaunches.class);
  /** What the tasks have read, with the time in seconds. */
  private final List<String> readings = new ArrayList<>();
  private final List<String> used = new ArrayList<>();
  private Error mistake;
  private RuntimeException error;

  @AfterEach
  void closeLog() {
    log.close();
  }

  @Test
  void usesWhatIsReadOnce() {
    add(1, "a");
    add(2, "b");
    assertEquals(List.of(), readings, "it is done in another thread");
    executor.advance(Duration.ofHours(1));
    assertEquals(List.of("a 0", "b 0"), readings);
    assertEquals(List.of("a", "b"), used);
    assertNothingIsLeft();
  }

  @Test
  void repeatsMoreAndMoreSeldomAndGivesUp() {
    loseDatabase();
    add(1, "a");
    executor.advance(Duration.ofHours(2));
    assertEquals(List.of("a 0", "a 5", "a 15", "a 35", "a 75", "a 155", "a 315", "a 615", "a 915", "a 1215", "a 1515"),
        readings);
    assertEquals(List.of(LATER.formatted(1), GIVEN_UP.formatted(1)), log.getMessages());
    assertNothingIsLeft();
  }

  @Test
  void stopsWhenDatabaseIsBack() {
    loseDatabase();
    add(1, "a");
    executor.advance(Duration.ofSeconds(14));
    error = null;
    executor.advance(Duration.ofHours(1));
    assertEquals(List.of("a 0", "a 5", "a 15"), readings);
    assertEquals(List.of("a"), used);
    assertNothingIsLeft();
  }

  @Test
  void doesNotRepeatOtherErrors() {
    error = new InvalidDataAccessApiUsageException("a mistake in the program");
    add(1, "a");
    executor.advance(Duration.ofHours(1));
    error = null;
    mistake = new NoClassDefFoundError("only this time");
    add(2, "b");
    executor.advance(Duration.ofHours(1));
    mistake = null;
    tasks.add(3L, () -> "c", result -> {
      throw new DataAccessResourceFailureException("not while reading");
    });
    executor.advance(Duration.ofHours(1));
    assertEquals(2, readings.size());
    assertEquals(List.of(FAILED.formatted(1), FAILED.formatted(2), FAILED.formatted(3)), log.getMessages());
    assertNothingIsLeft();
  }

  /**
   * The rules of one launch may wait for the analysis for different times, so a launch may have several tasks.
   */
  @Test
  void tellsOfLaunchOnceHoweverManyTasksItHas() {
    loseDatabase();
    add(1, "a");
    add(1, "b");
    executor.advance(Duration.ofHours(1));
    assertEquals(List.of(LATER.formatted(1), GIVEN_UP.formatted(1)), log.getMessages());

    error = new IllegalStateException("a mistake");
    add(2, "c");
    add(2, "d");
    executor.advance(Duration.ofHours(1));
    assertEquals(List.of(FAILED.formatted(2)), log.getMessages().subList(2, log.getMessages().size()));
    assertNothingIsLeft();
  }

  /**
   * Otherwise the last line about the launch would say that its messages come later.
   */
  @Test
  void tellsOfEveryOtherReason() {
    error = new IllegalStateException("a mistake");
    add(1, "a");
    tasks.<String>add(1L, () -> {
      throw new IllegalArgumentException("another one");
    }, used::add);
    tasks.<String>add(1L, () -> {
      throw new DataAccessResourceFailureException("no database");
    }, used::add);
    executor.advance(Duration.ofHours(1));
    assertEquals(List.of(FAILED.formatted(1), FAILED.formatted(1), LATER.formatted(1), GIVEN_UP.formatted(1)),
        log.getMessages());
  }

  /**
   * The second task first plans a retry, then fails for the same reason as the first one.
   */
  @Test
  void namesReasonAgainAfterItIsSaidToBeSentLater() {
    RuntimeException mistakeOfBoth = new IllegalStateException("a mistake");
    tasks.<String>add(1L, () -> {
      throw mistakeOfBoth;
    }, used::add);
    List<RuntimeException> errors = new ArrayList<>(List.of(new DataAccessResourceFailureException(""), mistakeOfBoth));
    tasks.<String>add(1L, () -> {
      throw errors.remove(0);
    }, used::add);
    executor.advance(Duration.ofHours(1));
    assertEquals(List.of(FAILED.formatted(1), LATER.formatted(1), FAILED.formatted(1)), log.getMessages());
  }

  @Test
  void goesOnAfterErrorOfJavaInUse() {
    tasks.add(1L, () -> "a", result -> {
      throw new NoClassDefFoundError("only this time");
    });
    add(2, "b");
    executor.advance(Duration.ofHours(1));
    assertEquals(List.of("b"), used);
    assertEquals(List.of(FAILED.formatted(1)), log.getMessages());
    assertNothingIsLeft();
  }

  @Test
  void leavesOldTasksOfLaunchThatIsFinishedAnew() {
    loseDatabase();
    add(1, "a");
    add(1, "b");
    add(2, "c");
    executor.run();
    error = null;
    tasks.restart(1L, () -> read("d"), used::add);
    executor.advance(Duration.ofHours(1));
    assertEquals(List.of("a 0", "b 0", "c 0", "d 0", "c 5"), readings);
    assertEquals(List.of("d", "c"), used);
  }

  /**
   * The old task may have read the new end already. Its result would send the message twice.
   */
  @Test
  void leavesWhatIsReadWhileLaunchIsFinishedAnew() {
    for (boolean isDatabaseLost : new boolean[]{false, true}) {
      used.clear();
      tasks.add(1L, () -> {
        tasks.restart(1L, () -> "new", used::add);
        if (isDatabaseLost) {
          throw new DataAccessResourceFailureException("no database");
        }
        return "old";
      }, used::add);
      executor.advance(Duration.ofHours(1));
      assertEquals(List.of("new"), used);
      assertEquals(List.of(), log.getMessages());
    }
  }

  @Test
  void namesWhatIsNotDoneWhenItIsClosed() {
    loseDatabase();
    add(1, "repeated");
    executor.run();
    add(2, "not begun");
    add(2, "not begun either");
    tasks.close();
    add(3, "late");
    add(3, "late too");
    executor.advance(Duration.ofHours(1));
    assertEquals(List.of("repeated 0"), readings);
    assertEquals(List.of(STOPPED.formatted(1), STOPPED.formatted(2), STOPPED.formatted(3)), log.getMessages(Level.ERROR));
  }

  @Test
  void usesNothingAfterItIsClosed() {
    tasks.add(1L, () -> {
      tasks.close();
      return "a";
    }, used::add);
    tasks.add(2L, () -> "b", used::add);
    executor.advance(Duration.ofHours(1));
    assertEquals(List.of(), used);
    assertEquals(List.of(STOPPED.formatted(1), STOPPED.formatted(2)), log.getMessages());
  }

  /**
   * A forgotten launch would be named when the plugin stops, long after its messages are sent.
   */
  private void assertNothingIsLeft() {
    int lines = log.getMessages().size();
    tasks.close();
    assertEquals(lines, log.getMessages().size(), log.getMessages().toString());
  }

  private void loseDatabase() {
    error = new DataAccessResourceFailureException("no database");
  }

  private void add(long launchId, String name) {
    tasks.add(launchId, () -> read(name), used::add);
  }

  private String read(String name) {
    readings.add(name + " " + Duration.ofNanos(executor.getTime()).toSeconds());
    if (mistake != null) {
      throw mistake;
    }
    if (error != null) {
      throw error;
    }
    return name;
  }
}
