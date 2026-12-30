package com.epam.reportportal.extension.telegram.rule;

import com.epam.reportportal.extension.telegram.analysis.Waiting;
import com.epam.reportportal.extension.telegram.rule.RuleSettings.Address;
import com.epam.reportportal.extension.telegram.rule.RuleSettings.AutoReport;
import com.epam.reportportal.extension.telegram.rule.RuleSettings.Content;
import com.epam.reportportal.extension.telegram.rule.RuleSettings.Triage;
import com.epam.reportportal.extension.telegram.template.MessageStyle;
import com.epam.ta.reportportal.entity.project.email.SenderCase;
import com.epam.ta.reportportal.entity.project.email.SenderCaseOptions;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.apache.commons.lang3.math.NumberUtils;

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
  private static final String QUIET_MINUTES = "analysisQuietMinutes";
  private static final String LIMIT_MINUTES = "analysisLimitMinutes";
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
  private static final double DEFAULT_QUIET_MINUTES = 3;
  private static final double DEFAULT_LIMIT_MINUTES = 30;
  private static final double SECONDS_IN_MINUTE = 60;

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
    Waiting waiting = settings.autoReport().waiting();
    return Map.of(COMPARED_BY, settings.content().comparedBy(), QUIET_MINUTES, toMinutes(waiting.quiet()), LIMIT_MINUTES,
        toMinutes(waiting.limit()), TIME_ZONE, style.zone().getId(), LANGUAGE, style.language().toLanguageTag(),
        FAILURE_LINE, style.failureLine());
  }

  private static double toMinutes(Duration duration) {
    return duration.toSeconds() / SECONDS_IN_MINUTE;
  }

  private RuleSettings read() {
    Waiting waiting = new Waiting(getMinutes(QUIET_MINUTES, DEFAULT_QUIET_MINUTES),
        getMinutes(LIMIT_MINUTES, DEFAULT_LIMIT_MINUTES));
    MessageStyle style = MessageStyle.of(getText(TIME_ZONE), getText(LANGUAGE), getWritten(FAILURE_LINE));
    return new RuleSettings(new Address(getText(CHAT), getText(TOKEN)),
        new AutoReport(isOn(AUTOMATIC), getText(CONDITION), waiting),
        new Content(getWritten(TEMPLATE), getWritten(PASSED_TEMPLATE), getComparedBy(), style, getTriage()),
        getOptions());
  }

  private Triage getTriage() {
    return isOn(TRIAGE) ? new Triage(true, getText(TRIAGE_TEXT), getText(TRIAGE_REPLY)) : Triage.OFF;
  }

  private List<String> getComparedBy() {
    return details.get(COMPARED_BY) instanceof List<?> keys ? keys.stream().map(String::valueOf).toList()
        : COMPARED_BY_OF_OLD_RULE;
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
   * @return the text as it is saved, with the spaces around it
   */
  private String getWritten(String name) {
    return Objects.toString(details.get(name), "");
  }

  private Duration getMinutes(String name, double byDefault) {
    double minutes = NumberUtils.toDouble(String.valueOf(details.get(name)), byDefault);
    return Duration.ofSeconds(Math.round(SECONDS_IN_MINUTE * minutes));
  }
}
