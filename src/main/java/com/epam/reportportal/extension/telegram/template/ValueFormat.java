package com.epam.reportportal.extension.telegram.template;

import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Locale;
import org.apache.commons.lang3.StringUtils;

/**
 * Writes values in the formats that follow {@code |} in a template:
 * <ul>
 * <li>{@code {status|PASSED=good|*=bad}} - replaces the value with a text; {@code *} matches anything, also in
 * {@code release/*};</li>
 * <li>{@code {startTime|dd.MM.yyyy HH:mm Europe/Berlin}} and {@code {duration|H:mm}} - patterns; without a zone the zone of
 * the rule is used;</li>
 * <li>{@code {newFailures.list|20}}, {@code {description|200}}, {@code {passingRate|0}} - the largest number of tests,
 * characters or decimal digits.</li>
 * </ul>
 *
 * @param zone     the time zone for a time whose format has no zone
 * @param language the language of month and day names
 * @param tests    the largest number of tests in a list, whatever the format says
 * @param letters  the largest number of characters in a text, whatever the format says
 */
public record ValueFormat(ZoneId zone, Locale language, int tests, int letters) {

  /**
   * A value for {@code tests} and {@code letters}.
   */
  public static final int NO_LIMIT = Integer.MAX_VALUE;

  static final ValueFormat DEFAULT = new ValueFormat(ZoneOffset.UTC, Locale.ENGLISH, NO_LIMIT, NO_LIMIT);

  /**
   * @param format may be empty
   * @return Telegram HTML; the texts from the format are not escaped
   * @throws RuntimeException when the format does not suit the value
   */
  public String write(Value value, String format) {
    return format.contains("=") ? choose(value, format) : value.write(format, this);
  }

  /**
   * Compares the options with the full value and not with the shortened one. So the choice does not change when the message
   * is too long.
   */
  private String choose(Value value, String format) {
    String whole = TelegramHtml.toPlainText(value.write("", withLimits(NO_LIMIT, NO_LIMIT)));
    for (String option : format.split("\\|")) {
      String name = TelegramHtml.toPlainText(StringUtils.substringBefore(option, "=").strip());
      if (option.contains("=") && value.isCalled(name, whole)) {
        return StringUtils.substringAfter(option, "=");
      }
    }
    return value.write("", this);
  }

  public ValueFormat withLimits(int newTests, int newLetters) {
    return new ValueFormat(zone, language, newTests, newLetters);
  }

  /**
   * Reads a format that is a number.
   */
  static int readNumber(String format, int byDefault) {
    return format.isEmpty() ? byDefault : Integer.parseInt(format.strip());
  }

  /**
   * Throws an error for a value that has no formats of its own.
   */
  static void refuse(String format) {
    if (!format.isEmpty()) {
      throw new IllegalArgumentException(format);
    }
  }
}
