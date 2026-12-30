/*
 * Copyright 2024 EPAM Systems
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
/*
 * Modified: part of reportportal-telegram-reports, based on plugin-telegram 1.1.0 by EPAM Systems.
 */
package com.epam.reportportal.extension.telegram.rule;

import com.epam.reportportal.extension.telegram.launch.LaunchAttributes;
import com.epam.reportportal.extension.telegram.launch.LaunchAttributes.Attribute;
import com.epam.ta.reportportal.entity.enums.LogicalOperator;
import com.epam.ta.reportportal.entity.enums.SendCase;
import com.epam.ta.reportportal.entity.launch.Launch;
import com.epam.ta.reportportal.entity.project.email.LaunchAttributeRule;
import com.epam.ta.reportportal.entity.project.email.SenderCase;
import com.epam.ta.reportportal.entity.project.email.SenderCaseOptions;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import org.apache.commons.collections.CollectionUtils;
import org.apache.commons.lang3.StringUtils;

/**
 * A Telegram rule with its settings: a saved one, or a draft that a user tries before saving it.
 *
 * @author <a href="mailto:andrei_piankouski@epam.com">Andrei Piankouski</a>
 */
public final class TelegramRule {

  /**
   * The type of a rule in ReportPortal. Every plugin has its own type.
   */
  public static final String TYPE = "telegram";

  private final SenderCase saved;
  private final RuleSettings settings;

  public TelegramRule(SenderCase saved) {
    this.saved = saved;
    this.settings = RuleDetails.read(saved);
  }

  /**
   * @param details the settings as a saved rule has them. The chat and the token may be encrypted or not
   */
  public static TelegramRule ofDraft(String name, Map<String, Object> details) {
    SenderCaseOptions options = new SenderCaseOptions();
    options.setOptions(details);
    SenderCase draft = new SenderCase();
    draft.setRuleName(name);
    draft.setRuleDetails(options);
    return new TelegramRule(draft);
  }

  /**
   * @return null for a draft
   */
  public Long getId() {
    return saved.getId();
  }

  public String getName() {
    return saved.getRuleName();
  }

  public boolean isEnabled() {
    return saved.isEnabled();
  }

  public RuleSettings getSettings() {
    return settings;
  }

  /**
   * @return the "In case" setting of ReportPortal, see {@link SendCases}
   */
  SendCase getSendCase() {
    return saved.getSendCase();
  }

  /**
   * Tells whether the name and the attributes of the launch match the rule. The results of the launch do not matter.
   */
  public boolean fits(Launch launch) {
    Set<String> names = saved.getLaunchNames();
    return (CollectionUtils.isEmpty(names) || names.contains(launch.getName())) && hasAttributes(launch);
  }

  private boolean hasAttributes(Launch launch) {
    Set<LaunchAttributeRule> wanted = saved.getLaunchAttributeRules();
    if (CollectionUtils.isEmpty(wanted)) {
      return true;
    }
    List<Attribute> attributes = LaunchAttributes.findVisible(launch);
    Predicate<LaunchAttributeRule> isFound = one -> attributes.stream().anyMatch(attribute -> isLike(attribute, one));
    return saved.getAttributesOperator() == LogicalOperator.AND ? wanted.stream().allMatch(isFound)
        : wanted.stream().anyMatch(isFound);
  }

  /**
   * An attribute of a rule may have no key. Then its value is searched under every key.
   */
  private static boolean isLike(Attribute attribute, LaunchAttributeRule wanted) {
    return StringUtils.equals(attribute.value(), wanted.getValue())
        && (StringUtils.isEmpty(wanted.getKey()) || wanted.getKey().equals(attribute.key()));
  }
}
