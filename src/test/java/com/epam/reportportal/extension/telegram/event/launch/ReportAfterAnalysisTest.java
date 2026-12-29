package com.epam.reportportal.extension.telegram.event.launch;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.epam.reportportal.extension.telegram.TestRules;
import com.epam.reportportal.extension.telegram.analysis.Waiting;
import com.epam.ta.reportportal.entity.enums.LaunchModeEnum;
import com.epam.ta.reportportal.entity.enums.StatusEnum;
import com.epam.ta.reportportal.entity.project.email.SenderCase;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ReportAfterAnalysisTest extends ListenerFixture {

  @Test
  void waitsForAnalysisWhenProjectHasIt() {
    autoAnalysis = true;
    finishLaunch(rule("usual", "1", "usual"), rule("usual too", "2", "usual"),
        rule("impatient", "3", "impatient", Map.of("analysisQuietMinutes", 0)));
    assertEquals(0, sent.size());

    afterAnalysis.get(new Waiting(Duration.ZERO, Duration.ofMinutes(30))).run();
    executor.run();
    assertEquals(List.of("impatient"), sent.stream().map(body -> body.get("text")).toList());
    rules.clear();
    rules.addAll(List.of(rule("usual too", "2", "changed", Map.of("analysisQuietMinutes", 5)),
        rule("impatient", "3", "not sent again"), rule("new", "4", "new")));
    afterAnalysis.get(new Waiting(Duration.ofMinutes(3), Duration.ofMinutes(30))).run();
    executor.run();
    assertEquals(List.of("impatient", "changed", "new"), sent.stream().map(body -> body.get("text")).toList());

    TestRules.setSwitches(project, Map.of("notifications.enabled", "false"));
    endAnalysis();
    assertEquals(3, sent.size());
  }

  /**
   * A condition replaces the "In case" setting, but not the name and the attributes of a rule. An extra message would be
   * stopped before Telegram, so the test checks the log too.
   */
  @Test
  void leavesOutRuleForOtherLaunchesThatWaitsAsLong() {
    Map<String, Object> condition = Map.of("condition", "{passingRate} > 0");
    SenderCase another = rule("another", "2", "another", condition);
    another.setLaunchNames(Set.of("Mobile Tests"));
    autoAnalysis = true;
    finishLaunch(rule("usual", "1", "usual", condition), another);
    assertNamed(List.of(), this::endAnalysis);
    assertEquals(List.of("1"), sent.stream().map(body -> body.get("chat_id")).toList());
  }

  /**
   * The setting is read again after the analysis, like all the other settings.
   */
  @Test
  void sendsByRulesThatAreAutomaticAfterAnalysis() {
    autoAnalysis = true;
    finishLaunch(rule("first", "1", "first"), rule("second", "2", "second", Map.of("automatic", false)));
    rules.clear();
    rules.addAll(List.of(rule("first", "1", "first", Map.of("automatic", false)), rule("second", "2", "second")));
    afterAnalysis.values().forEach(Runnable::run);
    executor.run();

    assertEquals(List.of("second"), sent.stream().map(body -> body.get("text")).toList());
  }

  @Test
  void leavesLaunchThatIsRunAgain() {
    String reason = "The messages of launch 73348 are left for the end of its rerun";
    autoAnalysis = true;
    finishLaunch(rule("usual", "1", "{status}"));
    launch.setStatus(StatusEnum.IN_PROGRESS);
    assertNamed(List.of(reason), this::endAnalysis);
    assertEquals(0, sent.size());

    launch.setStatus(StatusEnum.PASSED);
    launch.setEndTime(launch.getEndTime().plusSeconds(60));
    assertNamed(List.of(reason), this::endAnalysis);
    assertEquals(0, sent.size(), "the new end is waited for by the server that was told of it");

    finishLaunch(rule("usual", "1", "{status}"));
    endAnalysis();
    assertEquals(List.of("PASSED"), sent.stream().map(body -> body.get("text")).toList());
  }

  /**
   * ReportPortal does not report launches in the debug mode, but a user may move a launch there after its end.
   */
  @Test
  void leavesLaunchThatIsMovedToDebugModeDuringAnalysis() {
    autoAnalysis = true;
    finishLaunch(rule("usual", "1", "x"), rule("usual too", "2", "x"));
    launch.setMode(LaunchModeEnum.DEBUG);
    assertNamed(List.of("The messages of launch 73348 are not sent: it is in the debug mode now"), this::endAnalysis);
    assertEquals(List.of(), sent);
  }
}
