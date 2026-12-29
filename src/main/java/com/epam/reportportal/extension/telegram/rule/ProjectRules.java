package com.epam.reportportal.extension.telegram.rule;

import com.epam.ta.reportportal.entity.project.Project;
import java.util.Comparator;
import java.util.List;

/**
 * The Telegram rules of a project in the order of their creation.
 */
public final class ProjectRules {

  private final List<TelegramRule> rules;
  private final Project project;

  public ProjectRules(Project project) {
    this.project = project;
    rules = project.getSenderCases().stream().filter(rule -> TelegramRule.TYPE.equals(rule.getType()))
        .map(TelegramRule::new).sorted(Comparator.comparing(TelegramRule::getId)).toList();
  }

  public List<TelegramRule> getAll() {
    return rules;
  }

  /**
   * Reads the switches of the project only here, because ReportPortal needs a query to load them.
   *
   * @return the rules with Auto-report on; empty when notifications are switched off in the project
   */
  public List<TelegramRule> getAutomatic() {
    return new ProjectSwitches(project).isTelegramOn()
        ? rules.stream().filter(rule -> rule.isEnabled() && rule.getSettings().autoReport().isOn()).toList() : List.of();
  }
}
