package com.epam.reportportal.extension.telegram.condition;

import static com.epam.reportportal.extension.telegram.TestLaunches.launchWithCounts;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.TestLaunches;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison.FailedTest;
import com.epam.reportportal.extension.telegram.launch.LaunchValues;
import com.epam.reportportal.extension.telegram.launch.ValueWriter;
import com.epam.reportportal.extension.telegram.template.MessageRenderer;
import com.epam.reportportal.extension.telegram.template.MessageStyle;
import com.epam.reportportal.extension.telegram.template.MistakeException;
import com.epam.ta.reportportal.entity.ItemAttribute;
import com.epam.ta.reportportal.entity.launch.Launch;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ConditionTest {

  /**
   * 200 tests in 87 minutes: 170 passed, 30 failed. 24 failures are product bugs, 6 are to investigate. In the previous
   * launch 20 of 1000 tests failed.
   */
  private final LaunchValues values = TestLaunches.values(launchWithCounts(35, 200, 170, 30, 24, 6),
      () -> Optional.of(new LaunchComparison(launchWithCounts(34, 1000, 980, 20, 20, 0), List.of(), 4)));

  private void assertMet(String condition) {
    assertTrue(Condition.parse(condition).isMet(values), condition);
  }

  private void assertNotMet(String condition) {
    assertFalse(Condition.parse(condition).isMet(values), condition);
  }

  @Test
  void isMetWhenComparisonItNeedsHasFailed() {
    LaunchValues failed = TestLaunches.values(launchWithCounts(1, 200, 170, 30, 24, 6), () -> {
      throw new IllegalStateException("no database");
    });
    for (String condition : List.of("{newFailures} > 0", "{newFailures.list} > 0", "{fixed} > 5", "{previous.number}",
        "{previous.attributes.branch} = main", "{passingRate} < 1 or {newFailures} > 0", "not {newFailures}")) {
      assertTrue(Condition.parse(condition).isMet(failed), condition);
    }
    for (String condition : List.of("{passingRate} < 1", "{attributes.branch} = none")) {
      assertFalse(Condition.parse(condition).isMet(failed), condition);
    }
    assertThrows(MistakeException.class, () -> Condition.parse("{newFailures} >").isMet(failed));
  }

  @Test
  void countsEstimateInMinutesAsDuration() {
    Launch launch = launchWithCounts(1, 1, 1, 0, 0, 0);
    launch.setStartTime(Instant.parse("2026-12-24T10:00:00Z"));
    launch.setEndTime(Instant.parse("2026-12-24T10:13:00Z"));
    launch.setApproximateDuration(600.4567);
    LaunchValues slow = TestLaunches.values(launch);
    assertTrue(Condition.parse("{duration} > {approximateDuration} * 120%").isMet(slow));
    assertFalse(Condition.parse("{duration} > {approximateDuration} * 140%").isMet(slow));
    assertTrue(Condition.parse("{approximateDuration} = 10").isMet(slow));

    launch.setApproximateDuration(0);
    LaunchValues first = TestLaunches.values(launch);
    assertFalse(Condition.parse("{duration} > {approximateDuration} * 120%").isMet(first));
    assertThrows(MistakeException.class, () -> Condition.parse("{approximateDuration} > 10%").isMet(first));
  }

  @Test
  void comparesNumbers() {
    assertMet("{statistics$executions$failed} > 29");
    assertMet("{statistics$executions$failed}>=30");
    assertMet("${statistics.executions.failed} == 30");
    assertMet("{ statistics$executions$failed } = 30");
    assertMet("{statistics$executions$skipped} != 1");
    assertNotMet("{statistics$executions$failed} < 30");
    assertMet("-1 < {statistics$executions$skipped}");
    assertMet("{duration} > 87 and {duration} < 87.5");
    assertMet("{statistics$executions$cancelled} = 0 and {number} = 35");
  }

  @Test
  void multipliesWithoutSpaces() {
    assertMet("{duration} > 2*40 and {duration} < 2*{duration}");
    assertMet("{statistics$executions$failed}*2=60 and 300/{statistics$executions$failed}=10 and 100-(7+3)=90");
  }

  @Test
  void takesPercentAsPartOfAllTestsOfLaunch() {
    assertMet("{statistics$defects$product_bug$total} >= 12%");
    assertNotMet("{statistics$defects$product_bug$total} > 12%");
    assertMet("10% < {statistics$defects$product_bug$total}");
    assertMet("{statistics$defects$product_bug$total} + {statistics$defects$to_investigate$total} = 15%");
    assertNotMet("{statistics$defects$product_bug$total} + {statistics$defects$to_investigate$total} > 15%");
    assertMet("{statistics$defects$product_bug$total} = 12 %");
    assertMet("{previous.statistics$executions$failed} = 2% and {statistics$executions$failed} = 15%");
    assertMet("{statistics$executions$failed} - {previous.statistics$executions$failed} = 13%");
    assertNotMet("{statistics$executions$failed} + {previous.statistics$executions$failed} + 10% > 0");
    assertMet("{statistics$executions$failed} * 2 = 30% and {statistics$executions$failed} / 2 = 7.5%");
    assertMet("{statistics$executions$failed} + 5% = 40 and {statistics$executions$failed} + 10 = 20%");
  }

  @Test
  void takesPercentOfComparedTestsAsPartOfAllTests() {
    LaunchValues compared = TestLaunches.values(launchWithCounts(35, 200, 170, 30, 24, 6),
        () -> Optional.of(new LaunchComparison(launchWithCounts(34, 1000, 980, 20, 20, 0),
            Collections.nCopies(20, new FailedTest("a", "1.2")), 4)));
    for (String condition : List.of("{newFailures} = 10%", "{newFailures.list} = 10%", "{fixed} = 2%")) {
      assertTrue(Condition.parse(condition).isMet(compared), condition);
    }
  }

  @Test
  void takesPercentAsFactorAndRatio() {
    assertMet("{statistics$executions$failed} > {previous.statistics$executions$failed} * 110%");
    assertMet("{statistics$executions$failed} = {statistics$executions$total} * 15%");
    assertMet("{statistics$executions$failed} / {statistics$executions$total} = 15%");
    assertMet("{statistics$executions$failed} / {statistics$executions$total} = 0.15");
    assertMet("{statistics$executions$failed} / {previous.statistics$executions$failed} > 140%");
    assertMet("{duration} / {previous.duration} = 100% and {duration} < {previous.duration} * 120%");
    assertMet("100 * 10% = 10 and 50% * 50% = 25%");
  }

  @Test
  void comparesPercents() {
    assertMet("{passingRate} = 85 and {passingRate} = 85% and {passingRate} < 85,5");
    assertMet("{passingRate} / 50% = 170 and {passingRate} / {passingRate} = 1");
    assertMet("10 + {passingRate} = 95 and 95 - {passingRate} = 10%");
    assertMet("{passingRate} = {attributes.rate} and {attributes.rate} + 10% = 95 and 5% + {attributes.rate} = 90%");
    assertMet("{passingRate} < {previous.passingRate}");
    assertMet("{passingRate} = {previous.passingRate} - 13% and {passingRate} = {previous.passingRate} - 13");
    assertMet("{passingRate} > {previous.passingRate} * 80%");
  }

  @Test
  void comparesTexts() {
    assertMet("{attributes.branch} = release/10.0.5");
    assertMet("{attributes.branch} = 'RELEASE/*'");
    assertMet("{name} = \"Desktop tests\"");
    assertMet("{name} = *top* and {status} != passed");
    assertNotMet("{attributes.branch} = release");
    assertMet("{attributes.version} = 10.0.5 and {attributes.build} = 10*");
    assertMet("{attributes.none} != release and {attributes.none} = '' and {attributes.branch} != ''");
  }

  @Test
  void comparesEveryValueOfAttribute() {
    assertMet("{attributes.browser} = chrome and {attributes.browser} = FIRE* and chrome = {attributes.browser}");
    assertNotMet("{attributes.browser} != chrome or {attributes.browser} = safari");
    assertMet("{attributes.browser} != safari and {attributes.browser} != 'chrome, firefox'");
    assertNotMet("{attributes.browser} = {previous.attributes.name} or {attributes.browser} != {attributes.browser}");
    assertNotMet("{attributes.mask} = {attributes.build} or {attributes.build} = {attributes.mask}");
    assertMet("{attributes.browser} > dog and dog < {attributes.browser} and {attributes.browser} < dog");
  }

  @Test
  void takesAttributeAsTextThatMayBeVersion() {
    assertMet("{attributes.minor} = 8.10 and {attributes.minor} != 8.1 and {attributes.minor} != '8.1'");
    assertMet("{attributes.minor} > 8.9 and {attributes.version} >= 10.0.5 and {attributes.version} < 10.1");
    assertMet("{attributes.version} >= {previous.attributes.version}");
    assertMet("{attributes.build} > 99 and {attributes.build} * 2 = 210");
  }

  @Test
  void comparesVersionsPartByPart() {
    assertMet("{attributes.minor} < 8.10.1 and {attributes.minor} <= 8.10 and {attributes.minor} >= 8.10");
    assertMet("10.0.6 > {attributes.version} and 10.0.5 >= {attributes.version} and 10.0.5 <= {attributes.version}");
    assertNotMet("10.0.5 < {attributes.version} or 10.0.5 > {attributes.version}");
    assertNotMet("10.0.6 < {attributes.version} or 10.0.4 >= {attributes.version} or 10.0.6 <= {attributes.version}");
    assertNotMet("{attributes.minor} > 8.10 or {attributes.minor} < 8.10 or {attributes.minor} >= 8.10.0");
  }

  /**
   * Digits of other scripts count as letters.
   */
  @Test
  void comparesTextsOfOtherScripts() {
    Launch launch = launchWithCounts(1, 0, 0, 0, 0, 0);
    launch.setAttributes(Set.of(new ItemAttribute("part", "٣a", false)));
    LaunchValues arabic = TestLaunches.values(launch);
    assertTrue(Condition.parse("{attributes.part} < '٤a' and {attributes.part} > '٢a'").isMet(arabic));
    assertFalse(Condition.parse("{attributes.part} > '٤a'").isMet(arabic));
  }

  /**
   * This launch has begun in the evening by UTC, and in Moscow the next day has come.
   */
  @Test
  void comparesTimesInZoneOfRule() {
    Launch launch = launchWithCounts(1, 0, 0, 0, 0, 0);
    launch.setStartTime(Instant.parse("2026-12-24T22:50:57Z"));
    Condition today = Condition.parse("{startTime} = 2026-12-25* and {startTime} > 2026-12-25T01:50");
    assertTrue(today.isMet(TestLaunches.values(launch)));
    assertFalse(today.isMet(TestLaunches.values(launch, MessageStyle.of("UTC", "", ""))));
    assertTrue(Condition.parse("{startTime} = 2026-12-25T01:50:57+03:00 and 1 +2 = 3").isMet(TestLaunches.values(launch)),
        "as the message shows it");
  }

  @Test
  void comparesTimes() {
    assertMet("{startTime} > 2026-12-24 and {startTime} < 2026-12-25 and {startTime} = 2026-12-24*");
    assertNotMet("{startTime} < 2026-12-24 or {startTime} > 2026-12-24T23:00");
  }

  @Test
  void addsToRatioAndPercent() {
    assertMet("{statistics$executions$failed} / {statistics$executions$passed} + 1 > 1.17");
    assertMet("{statistics$executions$failed} / {statistics$executions$passed} + 1 < 1.18");
    assertMet("0.1 + 0.2 = 0.3 and {duration} + {previous.duration} > 174");
    assertNotMet("{statistics$executions$failed} / 0 = 5 or 0 / 0 = 0");
  }

  @Test
  void joinsConditions() {
    assertMet("{newFailures} > 0 or {fixed} > 0");
    assertMet("{newFailures} > 0 || {fixed} > 0 && not {statistics$executions$skipped}");
    assertNotMet("({newFailures} > 0 or {fixed} > 0) and {statistics$executions$skipped}");
    assertMet("({statistics$executions$failed} + 10) * 2 = 80");
    assertMet("!{newFailures} AND NOT ({fixed} = 0)");
    assertMet("2 + 2 * 2 = 6");
    assertMet("({fixed} = 4) and ".repeat(150) + "{fixed}");
  }

  @Test
  void readsValueAlone() {
    assertMet("{fixed}");
    assertNotMet("{newFailures}");
    assertNotMet("{newFailures.list}");
    assertNotMet("{rerun}");
    assertNotMet("{description}");
    assertMet("");
    assertMet("  ");
  }

  @Test
  void isNotMetByComparisonWithMissingValue() {
    LaunchValues first = TestLaunches.values(launchWithCounts(1, 0, 0, 0, 0, 0));
    for (String condition : List.of("{newFailures} > 0", "{newFailures} <= 0", "{newFailures} - 1 < 0",
        "{statistics$executions$failed} > {previous.statistics$executions$failed}", "{passingRate} < 95",
        "{attributes.none} > 5", "{attributes.none} > release", "{statistics$executions$failed} > 0%", "{newFailures} - 1",
        "{attributes.none} != 5", "5 != {attributes.none}", "{attributes.none} < release",
        "{newFailures} != 0", "0 != {newFailures}", "{newFailures} = 0", "{newFailures} > 0%",
        "{statistics$executions$failed} > {previous.statistics$executions$failed} * 110%")) {
      assertFalse(Condition.parse(condition).isMet(first), condition);
    }
    assertTrue(Condition.parse("not {previous.number}").isMet(first));
    assertTrue(Condition.parse("{statistics$executions$failed} = 0%").isMet(first));
  }

  /**
   * The percent is written as 0.0%, but it is not nothing, for a template too.
   */
  @Test
  void takesSmallPartForSomething() {
    LaunchValues values = TestLaunches.values(launchWithCounts(1, 2000, 1, 1999, 0, 0));
    assertTrue(Condition.parse("{passingRate}").isMet(values));
    assertEquals("rate 0.0%", MessageRenderer.render("rate {passingRate?}", new ValueWriter(values)));
  }
}
