package com.epam.reportportal.extension.telegram.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.epam.reportportal.extension.telegram.TestRules;
import com.epam.ta.reportportal.entity.project.Project;
import com.epam.ta.reportportal.entity.project.ProjectAttribute;
import com.epam.ta.reportportal.entity.project.email.SenderCase;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ProjectRulesTest {

  private static final Map<String, Object> AUTOMATIC = Map.of("automatic", true);
  private static final String ALL = "notifications.enabled";

  private final Project project = new Project(1L, "demo");

  @Test
  void hasRulesOfTelegramInOrderOfTheirIds() {
    assertEquals(List.of("first", "by hand", "off", "last"), getNames(new ProjectRules(createProject()).getAll()));
  }

  @Test
  void knowsWhichSendByThemselves() {
    assertAutomatic(true, Map.of(ALL, "true", ProjectSwitches.TELEGRAM, "true"));
    assertAutomatic(true, Map.of(ALL, "true"));
    assertAutomatic(false, Map.of(ALL, "true", ProjectSwitches.TELEGRAM, "false"));
    assertAutomatic(false, Map.of(ALL, "false", ProjectSwitches.TELEGRAM, "true"));
    assertAutomatic(false, Map.of(ProjectSwitches.TELEGRAM, "true"));
  }

  @Test
  void knowsWhetherProjectIsAnalyzed() {
    for (String value : List.of("true", "false")) {
      TestRules.setSwitches(project, Map.of("analyzer.isAutoAnalyzerEnabled", value));
      assertEquals("true".equals(value), new ProjectSwitches(project).isAutoAnalysisOn());
    }
    TestRules.setSwitches(project, Map.of());
    assertEquals(false, new ProjectSwitches(project).isAutoAnalysisOn());
  }

  /**
   * ReportPortal loads the switches by a separate query, so they are read only when needed.
   */
  @Test
  void doesNotAskForSwitchesOfProjectInVain() {
    Project unasked = new Project(1L, "demo") {
      @Override
      public Set<ProjectAttribute> getProjectAttributes() {
        throw new AssertionError("the switches are not needed");
      }
    };
    unasked.setSenderCases(Set.of(TestRules.rule(1, "first", AUTOMATIC)));
    assertEquals(List.of("first"), getNames(new ProjectRules(unasked).getAll()));
  }

  private void assertAutomatic(boolean isOn, Map<String, String> switches) {
    TestRules.setSwitches(createProject(), switches);
    assertEquals(isOn ? List.of("first", "last") : List.of(), getNames(new ProjectRules(project).getAutomatic()),
        switches.toString());
  }

  private Project createProject() {
    SenderCase off = TestRules.rule(4, "off", AUTOMATIC);
    off.setEnabled(false);
    SenderCase slack = TestRules.rule(3, "slack", AUTOMATIC);
    slack.setType("slack");
    project.setSenderCases(new LinkedHashSet<>(Set.of(TestRules.rule(5, "last", AUTOMATIC), off, slack,
        TestRules.rule(2, "by hand", Map.of()), TestRules.rule(1, "first", AUTOMATIC))));
    return project;
  }

  private static List<String> getNames(List<TelegramRule> rules) {
    return rules.stream().map(TelegramRule::getName).toList();
  }
}
