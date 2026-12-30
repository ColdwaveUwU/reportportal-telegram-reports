package com.epam.reportportal.extension.telegram.condition;

import static com.epam.reportportal.extension.telegram.TestLaunches.launchWithCounts;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.TestLaunches;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison;
import com.epam.reportportal.extension.telegram.launch.LaunchValues;
import com.epam.reportportal.extension.telegram.launch.ReportedLaunch;
import com.epam.reportportal.extension.telegram.template.MessageStyle;
import com.epam.reportportal.extension.telegram.template.MistakeException;
import com.epam.ta.reportportal.entity.launch.Launch;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ConditionMistakesTest {

  /**
   * 200 tests in 87 minutes: 170 passed, 30 failed. 24 failures are product bugs, 6 are to investigate. In the previous
   * launch 20 of 1000 tests failed.
   */
  private final LaunchValues values = TestLaunches.values(launchWithCounts(35, 200, 170, 30, 24, 6),
      () -> Optional.of(new LaunchComparison(launchWithCounts(34, 1000, 980, 20, 20, 0), List.of(), 4)));

  @Test
  void saysWhatIsNotUnderstood() {
    assertProblem("there is no value \"failed\", did you mean \"statistics$executions$failed\"?", "{failed} > 0");
    assertProblem("there is no value \"fixed?\", did you mean \"fixed\"?", "{fixed?} > 0");
    assertProblem("a value is missing at the end", "{fixed} >");
    assertProblem("a value is missing at the end", "{fixed} > 0 and ");
    assertProblem("a value is expected at \"> 3\"", "> 3");
    assertProblem("a bracket is not closed", "({fixed} > 0");
    assertProblem("\"tests\" is not understood; a text with spaces goes in quotes", "{name} = Desktop tests");
    assertProblem("\"5\" is not understood; a sign is expected there: < <= > >= = !=", "{fixed} 5");
    assertProblem("\"less than 95\" is not understood; a sign is expected there: < <= > >= = !=",
        "{fixed} = 1 and {passingRate} less than 95");
    assertProblem("\")\" is not understood; this bracket closes nothing", "not {previous.number})");
    assertProblem("\")\" is not understood; this bracket closes nothing", "({fixed} > 0))");
    assertProblem("\"5)\" is not understood; a sign is expected there: < <= > >= = !=", "({fixed} 5)");
    assertProblem("\"tests)\" is not understood; a text with spaces goes in quotes", "({name} = Desktop tests)");
    assertProblem("\"tests = {name}\" is not understood; a text with spaces goes in quotes", "Desktop tests = {name}");
    assertProblem("\"{newFailures} > 2\" is not understood; \"and\" or \"or\" is expected there",
        "({fixed} > 1) {newFailures} > 2");
    assertProblem("\"({newFailures} > 2)\" is not understood; \"and\" or \"or\" is expected there",
        "{fixed} > 1 ({newFailures} > 2)");
    assertProblem("\"2h\" is not a number", "{duration} > 2h");
    assertProblem("\"60-5\" is not a number", "{duration} > 60-5");
    assertProblem("\"many\" is not a number", "{statistics$executions$failed} = many");
    assertProblem("\"STOPPED\" is compared with nothing; the value and the sign go before each",
        "{status} = PASSED or STOPPED");
    assertProblem("\"5\" is compared with nothing; the value and the sign go before each", "{fixed} > 1 and not 5");
    assertProblem("\"STOPPED\" is compared with nothing; the value and the sign go before each", "{fixed} or STOPPED");
    assertProblem("\"STOPPED\" is compared with nothing; the value and the sign go before each",
        "{newFailures} and STOPPED");
    assertProblem("a number is compared with nothing; the value and the sign go before each", "{fixed} and 5 + 5");
    assertProblem("a comparison is no number; use and, or, not", "({fixed} > 1) + 1 > 0");
    assertProblem("a percent is compared only with a number of tests, a ratio or a percent", "{duration} > 10%");
    assertProblem("it is not clear what the percent is a part of; to add 10% multiply by 110%",
        "{duration} > {previous.duration} + 10%");
    assertProblem("there are too many brackets", "(".repeat(10_000));
    assertProblem("there are too many brackets", "(".repeat(101) + "{fixed}" + ")".repeat(101));
    Condition.parse("(".repeat(100) + "{fixed}" + ")".repeat(100));
    assertProblem("there are too many brackets", "not ".repeat(4_000) + "{fixed}");
  }

  @Test
  void saysWhatIsNoTime() {
    for (String time : List.of("22:00", "24.12.2026", "2026-13-01", "2026-12-24T25:00", "yesterday",
        "5", "2026T22", "2026-12T10:00", "2026-12-24T22.5")) {
      assertProblem("\"" + time + "\" is no time; write it as 2026-12-24 or 2026-12-24T22:00", "{startTime} > " + time);
    }
  }

  @Test
  void namesMistakeWhateverLaunchHas() {
    LaunchValues first = TestLaunches.values(launchWithCounts(1, 0, 0, 0, 0, 0));
    for (String condition : List.of("{newFailures} > many", "{previous.duration} > 10%", "{passingRate} = high",
        "{duration} > {passingRate}",
        "{previous.startTime} > 24.12.2026", "22:00 < {previous.endTime}", "{previous.startTime} = 5")) {
      assertThrows(MistakeException.class, () -> Condition.parse(condition).isMet(first), condition);
    }
  }

  /**
   * A missing number still counts as a number, so the same mistakes are found.
   */
  @Test
  void takesMissingNumberForNumber() {
    LaunchValues first = TestLaunches.values(launchWithCounts(1, 0, 0, 0, 0, 0));
    for (LaunchValues any : List.of(first, values)) {
      assertThrows(MistakeException.class, () -> Condition.parse("{previous.number} = ''").isMet(any));
      assertThrows(MistakeException.class, () -> Condition.parse("{previous.number} > 10%").isMet(any));
      assertFalse(Condition.parse("{previous.number} = 5 or {previous.number} > 10000").isMet(any));
    }
  }

  /**
   * An error of the plugin must not look like a mistake of the author.
   */
  @Test
  void doesNotTakeOtherErrorForMistake() {
    LaunchValues broken = new LaunchValues(new ReportedLaunch("docs", launchWithCounts(1, 1, 1, 0, 0, 0), ""),
        Optional::empty, id -> {
          throw new NumberFormatException();
        }, MessageStyle.DEFAULT);
    Launch owned = launchWithCounts(1, 1, 1, 0, 0, 0);
    owned.setUserId(5L);
    LaunchValues values = new LaunchValues(new ReportedLaunch("docs", owned, ""), Optional::empty, id -> {
      throw new NumberFormatException();
    }, MessageStyle.DEFAULT);
    assertTrue(Condition.parse("{owner} = deleted_user").isMet(broken));
    assertEquals(NumberFormatException.class,
        assertThrows(RuntimeException.class, () -> Condition.parse("{owner} = a").isMet(values)).getClass());
  }

  /**
   * Syntax is checked before any value is read.
   */
  @Test
  void isReadBeforeItIsAsked() {
    assertThrows(MistakeException.class, () -> Condition.parse("{fixed} >"));
    assertThrows(MistakeException.class, () -> Condition.parse("({fixed} > 1"));
    Condition.parse("{no such value} > many");
  }

  private void assertProblem(String expected, String condition) {
    assertEquals(expected,
        assertThrows(MistakeException.class, () -> Condition.parse(condition).isMet(values)).getMessage());
  }
}
