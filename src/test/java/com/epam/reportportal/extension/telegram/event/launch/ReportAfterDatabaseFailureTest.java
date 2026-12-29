package com.epam.reportportal.extension.telegram.event.launch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.event.LaunchFinishedPluginEvent;
import com.epam.reportportal.extension.telegram.TestLog;
import com.epam.reportportal.extension.telegram.TestRules;
import com.epam.ta.reportportal.entity.enums.LaunchModeEnum;
import com.epam.ta.reportportal.entity.enums.StatusEnum;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.InvalidDataAccessApiUsageException;

class ReportAfterDatabaseFailureTest extends ListenerFixture {

  @Test
  void sendsOnceWhenDatabaseFailsForMoment() {
    transactions.failAtStart(2);
    finishLaunch(rule("first", "1", "first"), rule("second", "2", "second"));
    assertEquals(List.of(), sent);
    executor.advance(Duration.ofHours(1));
    assertEquals(List.of("first", "second"), sent.stream().map(body -> body.get("text")).toList());
  }

  /**
   * All the messages are built, and none is sent yet.
   */
  @Test
  void sendsOnceWhenDatabaseFailsAfterMessagesAreBuilt() {
    autoAnalysis = true;
    finishLaunch(rule("first", "1", "first"), rule("second", "2", "second"));
    transactions.failAtEnd(3);
    endAnalysis();
    assertEquals(List.of(), sent);
    executor.advance(Duration.ofHours(1));
    assertEquals(List.of("first", "second"), sent.stream().map(body -> body.get("text")).toList());
  }

  /**
   * The error of the repository marks the transaction for rollback, although the other rules do not need the lost value.
   */
  @Test
  void sendsOthersAfterErrorOfDatabaseThatStays() {
    logins = () -> {
      transactions.spoil();
      throw new InvalidDataAccessApiUsageException("a mistake");
    };
    finishLaunch(rule("owner", "1", "{owner}"), rule("second", "2", "second"));
    assertEquals(List.of("second"), sent.stream().map(body -> body.get("text")).toList());
  }

  /**
   * Only an error of the database is worth a retry.
   */
  @Test
  void repeatsMessageDatabaseHasFailedInTheMiddle() {
    logins = () -> {
      logins = Optional::empty;
      throw new DataAccessResourceFailureException("no database");
    };
    finishLaunch(rule("first", "1", "first"), rule("owner", "2", "{owner}"));
    assertEquals(List.of(), sent);
    executor.advance(Duration.ofMinutes(1));
    assertEquals(List.of("first", "deleted_user"), sent.stream().map(body -> body.get("text")).toList());
  }

  @Test
  void looksAtLaunchAnewWhenDatabaseIsBack() {
    Map<Runnable, String> changes = Map.of(() -> launch.setMode(LaunchModeEnum.DEBUG), "is in the debug mode now",
        () -> launch.setStatus(StatusEnum.IN_PROGRESS), "for the end of its rerun",
        () -> launch.setEndTime(launch.getEndTime().plusSeconds(60)), "for the end of its rerun",
        () -> isLaunchDeleted = true, "Failed to process");
    changes.forEach((change, reason) -> {
      launch.setMode(LaunchModeEnum.DEFAULT);
      launch.setStatus(StatusEnum.FAILED);
      isLaunchDeleted = false;
      autoAnalysis = true;
      finishLaunch(rule("usual", "1", "x"));
      transactions.failAtStart(1);
      endAnalysis();
      change.run();
      try (TestLog log = new TestLog(LaunchTasks.class, AutomaticReports.class)) {
        executor.advance(Duration.ofHours(1));
        assertEquals(1, log.getMessages().size(), log.getMessages().toString());
        assertTrue(log.getMessages().get(0).contains(reason), log.getMessages().get(0));
      }
      assertEquals(List.of(), sent);
    });
  }

  @Test
  void sendsOnceWhenLaunchIsFinishedAnewBeforeDatabaseIsAskedAgain() {
    rules.add(rule("usual", "1", "{status}"));
    TestRules.setSwitches(project, Map.of("notifications.enabled", "true"));
    TelegramLaunchFinishEventListener listener = create();
    transactions.failAtStart(1);
    listener.onApplicationEvent(new LaunchFinishedPluginEvent(73348L, 1L, LINK));
    executor.run();
    launch.setStatus(StatusEnum.PASSED);
    launch.setEndTime(launch.getEndTime().plusSeconds(60));
    listener.onApplicationEvent(new LaunchFinishedPluginEvent(73348L, 1L, LINK));
    executor.advance(Duration.ofHours(1));
    assertEquals(List.of("PASSED"), sent.stream().map(body -> body.get("text")).toList());
  }
}
