package com.epam.reportportal.extension.telegram.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.epam.reportportal.extension.telegram.TestLaunches;
import com.epam.reportportal.extension.telegram.TestRepositories;
import com.epam.reportportal.extension.telegram.TestRules;
import com.epam.ta.reportportal.dao.TestItemRepository;
import com.epam.ta.reportportal.entity.enums.SendCase;
import com.epam.ta.reportportal.entity.launch.Launch;
import com.epam.ta.reportportal.entity.project.email.SenderCase;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SendCasesTest {

  @Test
  void countsEveryDefectTypeOnceInTheShare() {
    assertEquals(true, matches(Map.of("executions$total", 100, "defects$automation_bug$total", 15)));
    assertEquals(false, matches(Map.of("executions$total", 100, "defects$product_bug$total", 6)));
    assertEquals(true, matches(Map.of("executions$total", 100, "defects$product_bug$total", 6,
        "defects$automation_bug$total", 5)));
  }

  @Test
  void conditionTakesThePlaceOfTheChoice() {
    Map<String, Integer> counts = Map.of("executions$total", 100, "defects$product_bug$total", 6);
    assertEquals(true, matches(counts, Map.of("condition", "{passingRate} < 95")));
    assertEquals(false, matches(counts, Map.of("condition", " ")));
  }

  @Test
  void countsShareOfTestsWithIssues() {
    assertEquals(EnumSet.of(SendCase.ALWAYS), findMet(launch(0, 0, 0, 0, 0)));
    assertEquals(EnumSet.of(SendCase.ALWAYS), findMet(launch(100, 10, 0, 0, 0)));
    assertEquals(EnumSet.of(SendCase.ALWAYS, SendCase.MORE_10), findMet(launch(100, 5, 3, 3, 0)));
    assertEquals(EnumSet.of(SendCase.ALWAYS, SendCase.MORE_10, SendCase.TO_INVESTIGATE), findMet(launch(100, 5, 5, 5, 5)));
    assertEquals(EnumSet.of(SendCase.ALWAYS, SendCase.MORE_10, SendCase.MORE_20, SendCase.TO_INVESTIGATE),
        findMet(launch(100, 0, 0, 0, 50)));
    assertEquals(EnumSet.of(SendCase.ALWAYS, SendCase.MORE_10), findMet(launch(100, 20, 0, 0, 0)));
    assertEquals(EnumSet.of(SendCase.ALWAYS, SendCase.MORE_10, SendCase.MORE_20), findMet(launch(100, 21, 0, 0, 0)));
    assertEquals(EnumSet.of(SendCase.ALWAYS, SendCase.MORE_10, SendCase.MORE_20, SendCase.MORE_50),
        findMet(launch(100, 0, 0, 51, 0)));
    assertEquals(EnumSet.of(SendCase.ALWAYS, SendCase.FAILED), findMet(launch(100, 0, 0, 0, 0), true));
  }

  private static Set<SendCase> findMet(Launch launch) {
    return findMet(launch, false);
  }

  private static Set<SendCase> findMet(Launch launch, boolean hasIssues) {
    EnumSet<SendCase> met = EnumSet.noneOf(SendCase.class);
    Arrays.stream(SendCase.values()).filter(choice -> {
      SenderCase rule = TestRules.rule(1, "rule", Map.of());
      rule.setSendCase(choice);
      return sendCases(hasIssues).isMet(new TelegramRule(rule), launch);
    }).forEach(met::add);
    return met;
  }

  private static SendCases sendCases(boolean hasIssues) {
    return new SendCases(TestRepositories.repository(TestItemRepository.class, (method, arguments) -> hasIssues));
  }

  private static Launch launch(int total, int product, int system, int automation, int toInvestigate) {
    Launch launch = TestLaunches.launch(1);
    launch.setStatistics(TestLaunches.statistics(Map.of("executions$total", total, "defects$product_bug$total", product,
        "defects$system_issue$total", system, "defects$automation_bug$total", automation,
        "defects$to_investigate$total", toInvestigate)));
    return launch;
  }

  private static boolean matches(Map<String, Integer> counts) {
    return matches(counts, Map.of());
  }

  private static boolean matches(Map<String, Integer> counts, Map<String, Object> details) {
    Launch launch = TestLaunches.launch(1);
    launch.setStatistics(TestLaunches.statistics(counts));
    SenderCase rule = TestRules.rule(1, "rule", details);
    rule.setSendCase(SendCase.MORE_10);
    return new SendCases(null).isMet(new TelegramRule(rule), launch);
  }
}
