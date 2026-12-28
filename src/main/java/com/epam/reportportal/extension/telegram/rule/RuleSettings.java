package com.epam.reportportal.extension.telegram.rule;

import com.epam.reportportal.extension.telegram.analysis.AnalysisWaiter.Waiting;
import com.epam.reportportal.extension.telegram.template.MessageStyle;
import com.epam.ta.reportportal.entity.project.email.SenderCase;
import com.epam.ta.reportportal.entity.project.email.SenderCaseOptions;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;

/**
 * What a rule has for the plugin alone. ReportPortal keeps it in the details of the rule as it is, so the rules saved
 * before a setting appeared get its default.
 *
 * @param chatId      encrypted, as the token of the bot in {@code apiKey}, until {@link RuleSecrets} shows them
 * @param isAutomatic whether a finished launch is reported by itself: only when the rule says so. Any can be sent by hand
 * @param condition   see {@link Condition}; it takes the place of the choice of ReportPortal, which works without one
 * @param comparedBy  the attributes the previous launch has the same values of; one with {@code ?} is preferred only.
 *                    Without any the launches are compared by their name
 * @param waiting     how long the auto-analysis is waited for
 * @param style       how the values of the message are written: {@code timeZone}, {@code language}, {@code failureLine}
 * @param options     any other fields of the method sendMessage of Telegram
 */
public record RuleSettings(String chatId, String apiKey, String template, boolean isAutomatic, String condition,
                           List<String> comparedBy, Waiting waiting, MessageStyle style, Map<String, Object> options) {

  /**
   * For the rules saved before the attributes could be chosen: the page of the plugin saves the choice, an empty one too.
   */
  private static final List<String> COMPARED_BY_OF_OLD_RULE = List.of("platform", "provider", "version?");
  private static final double QUIET_MINUTES = 3;
  private static final double LIMIT_MINUTES = 30;

  public static RuleSettings of(SenderCase rule) {
    return of(Optional.ofNullable(rule.getRuleDetails()).map(SenderCaseOptions::getOptions).orElse(Map.of()));
  }

  public static RuleSettings of(Map<String, Object> details) {
    Map<String, Object> options = new LinkedHashMap<>();
    if (details.get("telegramOptions") instanceof Map<?, ?> given) {
      given.forEach((name, value) -> options.put(String.valueOf(name), value));
    }
    return new RuleSettings(getText(details, "chatId"), getText(details, "apiKey"), getText(details, "messageTemplate"),
        "true".equals(getText(details, "automatic")), getText(details, "condition"),
        details.get("comparedBy") instanceof List<?> keys ? keys.stream().map(String::valueOf).toList()
            : COMPARED_BY_OF_OLD_RULE,
        new Waiting(getMinutes(details, "analysisQuietMinutes", QUIET_MINUTES),
            getMinutes(details, "analysisLimitMinutes", LIMIT_MINUTES)),
        MessageStyle.of(getText(details, "timeZone"), getText(details, "language"),
            Objects.toString(details.get("failureLine"), "")), options);
  }

  /**
   * @param text a template in place of the one of the rule, which stays when the text is blank
   */
  public RuleSettings withTemplate(String text) {
    return StringUtils.isBlank(text) ? this
        : new RuleSettings(chatId, apiKey, text, isAutomatic, condition, comparedBy, waiting, style, options);
  }

  RuleSettings withAddress(String chatId, String apiKey) {
    return new RuleSettings(chatId, apiKey, template, isAutomatic, condition, comparedBy, waiting, style, options);
  }

  private static String getText(Map<String, Object> details, String name) {
    String text = Objects.toString(details.get(name), "");
    return "messageTemplate".equals(name) ? text : text.strip();
  }

  private static Duration getMinutes(Map<String, Object> details, String name, double byDefault) {
    return Duration.ofSeconds(Math.round(60 * NumberUtils.toDouble(String.valueOf(details.get(name)), byDefault)));
  }
}
