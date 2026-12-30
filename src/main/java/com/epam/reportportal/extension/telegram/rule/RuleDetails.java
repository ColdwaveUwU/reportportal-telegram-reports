package com.epam.reportportal.extension.telegram.rule;

import com.epam.reportportal.extension.telegram.rule.RuleSettings.Address;
import com.epam.reportportal.extension.telegram.rule.RuleSettings.AutoReport;
import com.epam.reportportal.extension.telegram.rule.RuleSettings.Content;
import com.epam.reportportal.extension.telegram.rule.RuleSettings.Triage;
import com.epam.reportportal.extension.telegram.template.MessageStyle;
import com.epam.ta.reportportal.entity.project.email.SenderCase;
import com.epam.ta.reportportal.entity.project.email.SenderCaseOptions;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Reads the settings from the details of a rule. ReportPortal stores the details without checks, so a value may have any
 * type. An old rule does not have the newer settings and gets their defaults here.
 */
public final class RuleDetails {

  public static final String CHAT = "chatId";
  public static final String TOKEN = "apiKey";
  private static final String TEMPLATE = "messageTemplate";
  private static final String PASSED_TEMPLATE = "passedTemplate";
  private static final String AUTOMATIC = "automatic";
  private static final String CONDITION = "condition";
  private static final String COMPARED_BY = "comparedBy";
  private static final String TIME_ZONE = "timeZone";
  private static final String LANGUAGE = "language";
  private static final String FAILURE_LINE = "failureLine";
  private static final String TRIAGE = "triage";
  private static final String TRIAGE_TEXT = "triageText";
  private static final String TRIAGE_REPLY = "triageReply";
  private static final String OPTIONS = "telegramOptions";

  /**
   * For the rules saved before this setting existed. The settings page always saves the setting, even when it is empty.
   */
  private static final List<String> COMPARED_BY_OF_OLD_RULE = List.of("platform", "provider", "version?");

  private final Map<String, Object> details;

  private RuleDetails(Map<String, Object> details) {
    this.details = details;
  }

  public static RuleSettings read(SenderCase rule) {
    return read(Optional.ofNullable(rule.getRuleDetails()).map(SenderCaseOptions::getOptions).orElse(Map.of()));
  }

  /**
   * @param details may contain other parameters too
   */
  public static RuleSettings read(Map<String, Object> details) {
    return new RuleDetails(details).read();
  }

  /**
   * @return the settings that have defaults, by their names: the value of the rule or the default
   */
  public static Map<String, Object> describe(RuleSettings settings) {
    MessageStyle style = settings.content().style();
    return Map.of(COMPARED_BY, settings.content().chooseCompared(), TIME_ZONE, style.zone().getId(), LANGUAGE,
        style.language().toLanguageTag(), FAILURE_LINE, style.failureLine());
  }

  private RuleSettings read() {
    MessageStyle style = MessageStyle.of(getText(TIME_ZONE), getText(LANGUAGE), getWritten(FAILURE_LINE));
    return new RuleSettings(new Address(getText(CHAT), getText(TOKEN)),
        new AutoReport(isOn(AUTOMATIC), getText(CONDITION)),
        new Content(getWritten(TEMPLATE), getWritten(PASSED_TEMPLATE), getComparedBy(), style, getTriage()),
        getOptions());
  }

  private Triage getTriage() {
    return isOn(TRIAGE) ? new Triage(true, getText(TRIAGE_TEXT), getText(TRIAGE_REPLY)) : Triage.OFF;
  }

  private List<String> getComparedBy() {
    return details.get(COMPARED_BY) instanceof List<?> keys
        ? keys.stream().filter(RuleDetails::isText).map(String::valueOf).distinct().toList() : COMPARED_BY_OF_OLD_RULE;
  }

  private Map<String, Object> getOptions() {
    Map<String, Object> options = new LinkedHashMap<>();
    if (details.get(OPTIONS) instanceof Map<?, ?> given) {
      given.forEach((name, value) -> options.put(String.valueOf(name), value));
    }
    return options;
  }

  private boolean isOn(String name) {
    return "true".equals(getText(name));
  }

  private String getText(String name) {
    return getWritten(name).strip();
  }

  /**
   * @return the text as it is saved, with the spaces around it; empty when the setting is no text
   */
  private String getWritten(String name) {
    Object value = details.get(name);
    return isText(value) ? String.valueOf(value) : "";
  }

  /**
   * Tells whether a value can be a text. An object or a list counts as a setting that is not there, as on the settings page.
   */
  private static boolean isText(Object value) {
    return !(value == null || value instanceof Map || value instanceof Collection);
  }
}
