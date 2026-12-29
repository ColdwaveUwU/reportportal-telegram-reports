package com.epam.reportportal.extension.telegram.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.TestLaunches;
import com.epam.reportportal.extension.telegram.TestRules;
import com.epam.ta.reportportal.entity.ItemAttribute;
import com.epam.ta.reportportal.entity.enums.LogicalOperator;
import com.epam.ta.reportportal.entity.launch.Launch;
import com.epam.ta.reportportal.entity.project.email.LaunchAttributeRule;
import com.epam.ta.reportportal.entity.project.email.SenderCase;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class TelegramRuleTest {

  /**
   * The condition and the "In case" setting do not matter here.
   */
  @Test
  void choosesLaunchesByName() {
    SenderCase rule = TestRules.rule(1, "rule", Map.of("condition", "{passingRate} < 0"));
    assertTrue(new TelegramRule(rule).fits(TestLaunches.launch(1)));
    rule.setLaunchNames(Set.of("Web", "Desktop"));
    assertTrue(new TelegramRule(rule).fits(TestLaunches.launch(1)));
    rule.setLaunchNames(Set.of("another launch"));
    assertFalse(new TelegramRule(rule).fits(TestLaunches.launch(1)));
  }

  @Test
  void choosesLaunchesByAttributes() {
    Launch launch = TestLaunches.launch(1);
    launch.setAttributes(Set.of(new ItemAttribute("branch", "main", false), new ItemAttribute(null, "nightly", false),
        new ItemAttribute("agent", "java", true)));
    assertEquals(List.of(true, true), match(launch));
    assertEquals(List.of(true, true), match(launch, "branch", "main"));
    assertEquals(List.of(false, false), match(launch, "branch", "dev"));
    assertEquals(List.of(false, false), match(launch, "other", "main"));
    assertEquals(List.of(true, true), match(launch, null, "main"));
    assertEquals(List.of(true, true), match(launch, null, "nightly"));
    assertEquals(List.of(false, false), match(launch, "agent", "java"));
    assertEquals(List.of(false, true), match(launch, "branch", "main", "branch", "dev"));
    assertEquals(List.of(true, true), match(launch, "branch", "main", null, "nightly"));
    assertEquals(List.of(true, true), match(launch, "", "main"));
    assertEquals(List.of(false, false), match(launch, "", "dev"));
  }

  /**
   * @return whether the launch fits a rule that needs all the attributes, and a rule that needs any of them
   */
  private static List<Boolean> match(Launch launch, String... attributes) {
    Set<LaunchAttributeRule> chosen = new HashSet<>();
    for (int index = 0; index < attributes.length; index += 2) {
      chosen.add(TestRules.attribute(attributes[index], attributes[index + 1]));
    }
    return List.of(LogicalOperator.AND, LogicalOperator.OR).stream().map(operator -> {
      SenderCase rule = TestRules.rule(1, "rule", Map.of());
      rule.setLaunchAttributeRules(chosen);
      rule.setAttributesOperator(operator);
      return new TelegramRule(rule).fits(launch);
    }).toList();
  }
}
