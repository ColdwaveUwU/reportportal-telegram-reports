package com.epam.reportportal.extension.telegram.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.comparison.LaunchComparison;
import com.epam.reportportal.extension.telegram.template.LaunchValues;
import com.epam.reportportal.extension.telegram.template.MessageStyle;
import com.epam.ta.reportportal.entity.ItemAttribute;
import com.epam.ta.reportportal.entity.enums.StatusEnum;
import com.epam.ta.reportportal.entity.launch.Launch;
import com.epam.ta.reportportal.entity.statistics.Statistics;
import com.epam.ta.reportportal.entity.statistics.StatisticsField;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ConditionTest {

  /**
   * 200 tests in 87 minutes: 170 passed, 30 failed - 24 of product bugs, 6 to investigate. In the previous launch 20 of
   * 1000 failed.
   */
  private final LaunchValues values = new LaunchValues("docs", launch(35, 200, 170, 30, 24, 6), "",
      () -> Optional.of(new LaunchComparison(launch(34, 1000, 980, 20, 20, 0), List.of(), 4)),
      id -> Optional.empty(), MessageStyle.DEFAULT);

  private void assertMet(String condition) {
    assertTrue(Condition.isMet(condition, values), condition);
  }

  private void assertNotMet(String condition) {
    assertFalse(Condition.isMet(condition, values), condition);
  }

  @Test
  void isMetWhenComparisonItNeedsHasFailed() {
    LaunchValues failed = new LaunchValues("docs", launch(1, 200, 170, 30, 24, 6), "", () -> {
      throw new IllegalStateException("no database");
    }, id -> Optional.empty(), MessageStyle.DEFAULT);
    for (String condition : List.of("{newFailures} > 0", "{newFailures.list} > 0", "{fixed} > 5", "{previous.number}",
        "{previous.attributes.branch} = main", "{passingRate} < 1 or {newFailures} > 0", "not {newFailures}")) {
      assertTrue(Condition.isMet(condition, failed), condition);
    }
    for (String condition : List.of("{passingRate} < 1", "{attributes.branch} = none")) {
      assertFalse(Condition.isMet(condition, failed), condition);
    }
    assertThrows(IllegalArgumentException.class, () -> Condition.isMet("{newFailures} >", failed));
  }

  @Test
  void countsEstimateInMinutesAsDuration() {
    Launch launch = launch(1, 1, 1, 0, 0, 0);
    launch.setStartTime(Instant.parse("2026-12-24T10:00:00Z"));
    launch.setEndTime(Instant.parse("2026-12-24T10:13:00Z"));
    launch.setApproximateDuration(600.4567);
    LaunchValues slow = new LaunchValues("docs", launch, "", Optional::empty, id -> Optional.empty(), MessageStyle.DEFAULT);
    assertTrue(Condition.isMet("{duration} > {approximateDuration} * 120%", slow));
    assertFalse(Condition.isMet("{duration} > {approximateDuration} * 140%", slow));
    assertTrue(Condition.isMet("{approximateDuration} = 10", slow));

    launch.setApproximateDuration(0);
    LaunchValues first = new LaunchValues("docs", launch, "", Optional::empty, id -> Optional.empty(), MessageStyle.DEFAULT);
    assertFalse(Condition.isMet("{duration} > {approximateDuration} * 120%", first));
    assertThrows(IllegalArgumentException.class, () -> Condition.isMet("{approximateDuration} > 10%", first));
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
    assertMet("{statistics$executions$failed} + 5% = 40 and {statistics$executions$failed} + 10 = 20%");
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
  void joinsConditions() {
    assertMet("{newFailures} > 0 or {fixed} > 0");
    assertMet("{newFailures} > 0 || {fixed} > 0 && not {statistics$executions$skipped}");
    assertNotMet("({newFailures} > 0 or {fixed} > 0) and {statistics$executions$skipped}");
    assertMet("({statistics$executions$failed} + 10) * 2 = 80");
    assertMet("!{newFailures} AND NOT ({fixed} = 0)");
    assertMet("2 + 2 * 2 = 6");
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
    LaunchValues first = new LaunchValues("docs", launch(1, 0, 0, 0, 0, 0), "", Optional::empty,
        id -> Optional.empty(), MessageStyle.DEFAULT);
    for (String condition : List.of("{newFailures} > 0", "{newFailures} <= 0", "{newFailures} - 1 < 0",
        "{statistics$executions$failed} > {previous.statistics$executions$failed}", "{passingRate} < 95",
        "{attributes.none} > 5", "{attributes.none} > release", "{statistics$executions$failed} > 0%", "{newFailures} - 1",
        "{newFailures} != 0", "0 != {newFailures}", "{newFailures} = 0", "{newFailures} > 0%",
        "{statistics$executions$failed} > {previous.statistics$executions$failed} * 110%")) {
      assertFalse(Condition.isMet(condition, first), condition);
    }
    assertTrue(Condition.isMet("not {previous.number}", first));
  }

  @Test
  void saysWhatIsNotUnderstood() {
    assertProblem("there is no value \"failed\", did you mean \"statistics$executions$failed\"?", "{failed} > 0");
    assertProblem("a value is missing at the end", "{fixed} >");
    assertProblem("a value is missing at the end", "{fixed} > 0 and ");
    assertProblem("a value is expected at \"> 3\"", "> 3");
    assertProblem("a bracket is not closed", "({fixed} > 0");
    assertProblem("\"tests\" is not understood; a text with spaces goes in quotes", "{name} = Desktop tests");
    assertProblem("\"5\" is not understood; a text with spaces goes in quotes", "{fixed} 5");
    assertProblem("\"2h\" is not a number", "{duration} > 2h");
    assertProblem("\"60-5\" is not a number", "{duration} > 60-5");
    assertProblem("\"many\" is not a number", "{statistics$executions$failed} = many");
    assertProblem("\"STOPPED\" is compared with nothing; the value and the sign go before each",
        "{status} = PASSED or STOPPED");
    assertProblem("\"5\" is compared with nothing; the value and the sign go before each", "{fixed} > 1 and not 5");
    assertProblem("a comparison is no number; use and, or, not", "({fixed} > 1) + 1 > 0");
    assertProblem("a percent is compared only with a number of tests, a ratio or a percent", "{duration} > 10%");
    assertProblem("it is not clear what the percent is a part of; to add 10% multiply by 110%",
        "{duration} > {previous.duration} + 10%");
    assertProblem("there are too many brackets", "(".repeat(10_000));
    assertProblem("there are too many brackets", "not ".repeat(10_000) + "{fixed}");
  }

  @Test
  void namesMistakeWhateverLaunchHas() {
    LaunchValues first = new LaunchValues("docs", launch(1, 0, 0, 0, 0, 0), "", Optional::empty,
        id -> Optional.empty(), MessageStyle.DEFAULT);
    for (String condition : List.of("{newFailures} > many", "{previous.duration} > 10%", "{passingRate} = high")) {
      assertThrows(IllegalArgumentException.class, () -> Condition.isMet(condition, first), condition);
    }
  }

  private void assertProblem(String expected, String condition) {
    assertEquals(expected,
        assertThrows(IllegalArgumentException.class, () -> Condition.isMet(condition, values)).getMessage());
  }

  private static Launch launch(long number, int total, int passed, int failed, int productBugs, int toInvestigate) {
    Launch launch = new Launch(number);
    launch.setNumber(number);
    launch.setName("Desktop tests");
    launch.setStatus(StatusEnum.FAILED);
    launch.setStartTime(Instant.parse("2026-12-24T19:50:57Z"));
    launch.setEndTime(Instant.parse("2026-12-24T21:18:03Z"));
    launch.setAttributes(Set.of(new ItemAttribute("branch", "release/10.0.5", false),
        new ItemAttribute("build", "105", false), new ItemAttribute("version", "10.0.5", false),
        new ItemAttribute("minor", "8.10", false), new ItemAttribute("browser", "firefox", false),
        new ItemAttribute("browser", "chrome", false)));
    Set<Statistics> statistics = new LinkedHashSet<>();
    Map.of("statistics$executions$total", total, "statistics$executions$passed", passed, "statistics$executions$failed",
            failed, "statistics$defects$product_bug$total", productBugs, "statistics$defects$to_investigate$total",
            toInvestigate)
        .forEach((field, count) -> statistics.add(new Statistics(new StatisticsField(field), count)));
    launch.setStatistics(statistics);
    return launch;
  }
}
