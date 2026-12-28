package com.epam.reportportal.extension.telegram.event.launch.resolver;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.epam.ta.reportportal.entity.enums.SendCase;
import com.epam.ta.reportportal.entity.launch.Launch;
import com.epam.ta.reportportal.entity.project.email.SenderCase;
import com.epam.ta.reportportal.entity.project.email.SenderCaseOptions;
import com.epam.ta.reportportal.entity.statistics.Statistics;
import com.epam.ta.reportportal.entity.statistics.StatisticsField;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SenderCaseMatcherTest {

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
    assertEquals(true, matches(counts, Map.of("condition", "{passingRate} < 95"), Set.of()));
    assertEquals(false, matches(counts, Map.of("condition", " "), Set.of()));
    assertEquals(false, matches(counts, Map.of("condition", "{passingRate} < 95"), Set.of("another launch")));
  }

  private static boolean matches(Map<String, Integer> counts) {
    return matches(counts, Map.of(), Set.of());
  }

  private static boolean matches(Map<String, Integer> counts, Map<String, Object> details, Set<String> launchNames) {
    Set<Statistics> statistics = new HashSet<>();
    counts.forEach((name, count) -> statistics.add(new Statistics(new StatisticsField("statistics$" + name), count)));
    Launch launch = new Launch(1L);
    launch.setName("demo");
    launch.setStatistics(statistics);
    SenderCase rule = new SenderCase();
    rule.setSendCase(SendCase.MORE_10);
    rule.setRuleDetails(new SenderCaseOptions(details));
    rule.setLaunchNames(launchNames);
    return new SenderCaseMatcher(null).isSenderCaseMatched(rule, launch);
  }
}
