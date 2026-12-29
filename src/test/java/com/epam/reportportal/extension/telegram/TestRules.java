package com.epam.reportportal.extension.telegram;

import com.epam.ta.reportportal.entity.attribute.Attribute;
import com.epam.ta.reportportal.entity.enums.SendCase;
import com.epam.ta.reportportal.entity.project.Project;
import com.epam.ta.reportportal.entity.project.ProjectAttribute;
import com.epam.ta.reportportal.entity.project.email.LaunchAttributeRule;
import com.epam.ta.reportportal.entity.project.email.SenderCase;
import com.epam.ta.reportportal.entity.project.email.SenderCaseOptions;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Rules and projects as ReportPortal stores them.
 */
public final class TestRules {

  private TestRules() {
  }

  /**
   * An enabled Telegram rule for all launches.
   */
  public static SenderCase rule(long id, String name, Map<String, Object> details) {
    SenderCase rule = new SenderCase();
    rule.setId(id);
    rule.setRuleName(name);
    rule.setType("telegram");
    rule.setEnabled(true);
    rule.setSendCase(SendCase.ALWAYS);
    rule.setRuleDetails(new SenderCaseOptions(new HashMap<>(details)));
    return rule;
  }

  /**
   * An attribute in a rule. ReportPortal compares such attributes by id, so every attribute gets its own id.
   */
  public static LaunchAttributeRule attribute(String key, String value) {
    LaunchAttributeRule attribute = new LaunchAttributeRule();
    attribute.setId((long) (key + ":" + value).hashCode());
    attribute.setKey(key);
    attribute.setValue(value);
    return attribute;
  }

  /**
   * @param switches the values of the project attributes by their names
   */
  public static void setSwitches(Project project, Map<String, String> switches) {
    project.setProjectAttributes(switches.entrySet().stream().map(given -> {
      Attribute attribute = new Attribute();
      attribute.setName(given.getKey());
      return new ProjectAttribute().withAttribute(attribute).withProject(project).withValue(given.getValue());
    }).collect(Collectors.toSet()));
  }
}
