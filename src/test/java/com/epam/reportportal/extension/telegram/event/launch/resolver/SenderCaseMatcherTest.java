package com.epam.reportportal.extension.telegram.event.launch.resolver;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.epam.ta.reportportal.entity.enums.SendCase;
import com.epam.ta.reportportal.entity.launch.Launch;
import com.epam.ta.reportportal.entity.project.email.SenderCase;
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

  private static boolean matches(Map<String, Integer> counts) {
    Set<Statistics> statistics = new HashSet<>();
    counts.forEach((name, count) -> statistics.add(new Statistics(new StatisticsField("statistics$" + name), count)));
    Launch launch = new Launch(1L);
    launch.setStatistics(statistics);
    SenderCase rule = new SenderCase();
    rule.setSendCase(SendCase.MORE_10);
    return new SenderCaseMatcher(null).isSenderCaseMatched(rule, launch);
  }
}
