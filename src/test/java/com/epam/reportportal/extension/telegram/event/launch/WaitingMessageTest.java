package com.epam.reportportal.extension.telegram.event.launch;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.epam.ta.reportportal.entity.enums.LaunchModeEnum;
import com.epam.ta.reportportal.entity.enums.StatusEnum;
import com.epam.ta.reportportal.entity.project.email.SenderCase;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class WaitingMessageTest extends ListenerFixture {

  /**
   * A retry may come half an hour later. By then a user may have switched the rule off or corrected the chat.
   */
  @Test
  void sendsWaitingMessageAsItsRuleSaysByThen() {
    isTelegramBusy = true;
    finishLaunch(rule("changed", "1", "changed"), rule("by hand", "2", "by hand"), rule("off", "3", "off"),
        rule("deleted", "4", "deleted"), rule("same", "5", "same"), rule("of others", "6", "of others"));
    assertEquals(List.of(), sent);

    isTelegramBusy = false;
    SenderCase off = rule("off", "3", "off");
    off.setEnabled(false);
    SenderCase ofOthers = rule("of others", "6", "of others");
    ofOthers.setLaunchNames(Set.of("Mobile Tests"));
    rules.clear();
    rules.addAll(List.of(rule("changed", "@new", "another text", Map.of("telegramOptions", Map.of("x", 1))),
        rule("by hand", "2", "by hand", Map.of("automatic", false)), off, rule("same", "5", "same"), ofOthers));
    executor.advance(Duration.ofMinutes(1));
    assertEquals(Set.of("@new changed 1", "5 same null"), sent.stream()
        .map(body -> body.get("chat_id") + " " + body.get("text") + " " + body.get("x")).collect(Collectors.toSet()));
  }

  @Test
  void asksRuleOfWaitingMessageWhenItsLaunchIsDeleted() {
    isTelegramBusy = true;
    finishLaunch(rule("changed", "1", "changed"), rule("off", "2", "off"));
    isTelegramBusy = false;
    isLaunchDeleted = true;
    SenderCase off = rule("off", "2", "off");
    off.setEnabled(false);
    rules.clear();
    rules.addAll(List.of(rule("changed", "@new", "changed"), off));
    executor.advance(Duration.ofMinutes(1));
    assertEquals(List.of("@new"), sent.stream().map(body -> body.get("chat_id")).toList());
  }

  @Test
  void dropsWaitingMessageOfDeletedProject() {
    isTelegramBusy = true;
    finishLaunch(rule("waits", "1", "waits"));
    isTelegramBusy = false;
    isProjectDeleted = true;
    executor.advance(Duration.ofMinutes(1));
    assertEquals(List.of(), sent);
  }

  /**
   * The waiting message describes results that no longer exist.
   */
  @Test
  void leavesWaitingMessageOfLaunchThatIsRunAgain() {
    for (boolean isFinishedAnew : new boolean[]{false, true}) {
      isTelegramBusy = true;
      finishLaunch(rule("usual", "1", "{status}"));
      isTelegramBusy = false;
      if (isFinishedAnew) {
        launch.setEndTime(launch.getEndTime().plusSeconds(60));
      } else {
        launch.setStatus(StatusEnum.IN_PROGRESS);
      }
      assertNamed(List.of("The message of rule 'usual' for launch 73348 is not sent: the launch is run again, and its new "
          + "end has a message of its own"), () -> executor.advance(Duration.ofMinutes(1)));
      launch.setStatus(StatusEnum.PASSED);
    }
    assertEquals(List.of(), sent);

    finishLaunch(rule("usual", "1", "{status}"));
    executor.advance(Duration.ofHours(1));
    assertEquals(List.of("PASSED"), sent.stream().map(body -> body.get("text")).toList());
  }

  @Test
  void namesEveryWaitingMessageOfLaunchThatIsMovedToDebugMode() {
    isTelegramBusy = true;
    finishLaunch(rule("first", "1", "x"), rule("second", "1", "x"), rule("third", "2", "x"));
    isTelegramBusy = false;
    launch.setMode(LaunchModeEnum.DEBUG);
    assertNamed(Stream.of("first", "second", "third").map(rule -> "The message of rule '" + rule
        + "' for launch 73348 is not sent: the launch is in the debug mode now").toList(),
        () -> executor.advance(Duration.ofMinutes(1)));
    assertEquals(List.of(), sent);
  }

  @Test
  void namesEveryWaitingMessageItsRuleDoesNotSendAnyMore() {
    isTelegramBusy = true;
    finishLaunch(rule("by hand", "1", "x"), rule("deleted", "2", "x"), rule("same", "3", "x"));
    isTelegramBusy = false;
    rules.clear();
    rules.addAll(List.of(rule("by hand", "1", "x", Map.of("automatic", false)), rule("same", "3", "x")));
    assertNamed(Stream.of("by hand", "deleted").map(rule -> "The message of rule '" + rule
        + "' for launch 73348 is not sent: the rule has been changed and does not send it any more").toList(),
        () -> executor.advance(Duration.ofMinutes(1)));
    assertEquals(1, sent.size());
  }
}
