package com.epam.reportportal.extension.telegram.template;

import static com.epam.reportportal.extension.telegram.utils.TelegramHtml.escape;

import com.epam.reportportal.extension.telegram.utils.TelegramHtml;
import com.epam.reportportal.extension.telegram.utils.TextPattern;
import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.time.DurationFormatUtils;

/**
 * Writes a value the way a template asks for after {@code |}:
 * <ul>
 * <li>{@code {status|PASSED=good|*=bad}} - a text for a value, {@code *} is anything, as in {@code release/*};</li>
 * <li>{@code {startTime|dd.MM.yyyy HH:mm Europe/Berlin}}, in the zone of the rule without one of its own, and
 * {@code {duration|H:mm}};</li>
 * <li>{@code {newFailures.list|20}}, {@code {description|200}}, {@code {passingRate|0}} - at most so many tests, letters
 * or digits after the point.</li>
 * </ul>
 *
 * @param zone     the zone of a time whose format names none
 * @param language the language of the names of months and days
 * @param tests    how many tests a list has at most, whatever its format asks for
 * @param letters  how many letters a text has at most, whatever its format asks for
 */
record ValueFormat(ZoneId zone, Locale language, int tests, int letters) {

  static final ValueFormat DEFAULT = new ValueFormat(ZoneOffset.UTC, Locale.ENGLISH, Integer.MAX_VALUE,
      Integer.MAX_VALUE);

  private static final int LISTED_TESTS = 10;
  private static final int TEXT_LENGTH = 1970;
  private static final int PERCENT_DIGITS = 1;

  /**
   * A letter of a pattern that is a zone as well: the pattern writes the offset by it.
   */
  private static final String OFFSET = "Z";

  /**
   * What looks like a zone and would be read as a pattern: an offset, a region, or an abbreviation such as {@code MSK},
   * the month, the parts of a second and the hour. A pattern of its own has the letters of one kind together or signs
   * between them. No word is read twice, or a long one would take a minute.
   */
  private static final Pattern UNKNOWN_ZONE = Pattern.compile("(?<!\\S)\\(?[+-]\\d|(?<!\\w)[A-Z]([a-z])(?!\\1)[a-z]\\w*+/"
      + "|(?<![a-zA-Z])(?![a-zA-Z]*([a-zA-Z])\\2)(?:[A-Z]{3,}|[a-z]{3,})(?![a-zA-Z])");
  private static final Pattern QUOTED = Pattern.compile("'[^']*'");

  /**
   * @param format may be empty
   * @return Telegram HTML; what the format itself adds is taken as it is
   * @throws RuntimeException when the format does not suit the value
   */
  String write(Object value, String format) {
    if (format.contains("=")) {
      return choose(value, format);
    }
    if (value instanceof Instant time) {
      return writeTime(time, format);
    }
    if (value instanceof Duration duration) {
      return format.isEmpty() ? describe(duration) : DurationFormatUtils.formatDuration(duration.toMillis(), format);
    }
    if (value instanceof Percent percent) {
      return percent.format(getNumber(format, PERCENT_DIGITS));
    }
    if (value instanceof List<?> lines) {
      int limit = Math.min(tests, getNumber(format, LISTED_TESTS));
      String shown = lines.stream().limit(limit).map(String::valueOf).collect(Collectors.joining("\n"));
      return lines.size() > limit ? shown + "\n… +" + (lines.size() - limit) : shown;
    }
    String text = String.valueOf(value);
    if (text.isEmpty() || (format.isEmpty() && text.length() <= Math.min(letters, TEXT_LENGTH))) {
      return escape(text);
    }
    if (!(value instanceof String)) {
      throw new IllegalArgumentException(format);
    }
    return escape(cut(text, Math.min(letters, getNumber(format, TEXT_LENGTH))));
  }

  /**
   * The zone is the last word of the format. A time without a format is written in full, with its offset.
   */
  private String writeTime(Instant time, String format) {
    int end = format.lastIndexOf(' ');
    ZoneId own = findZone(format.substring(end + 1));
    String pattern = own == null ? format : format.substring(0, Math.max(end, 0));
    ZoneId used = own == null ? zone : own;
    if (pattern.isBlank()) {
      return ZoneOffset.UTC.equals(used.getRules().getOffset(time)) ? time.toString()
          : DateTimeFormatter.ISO_OFFSET_DATE_TIME.withZone(used).format(time);
    }
    if (UNKNOWN_ZONE.matcher(QUOTED.matcher(pattern).replaceAll("''")).find()) {
      throw new IllegalArgumentException(format);
    }
    return DateTimeFormatter.ofPattern(pattern, language).withZone(used).format(time);
  }

  private static ZoneId findZone(String name) {
    try {
      return OFFSET.equals(name) ? null : ZoneId.of(name);
    } catch (DateTimeException e) {
      return null;
    }
  }

  /**
   * Counts whole characters: a half of an emoji makes Telegram refuse the message.
   */
  private static String cut(String text, int limit) {
    return text.codePointCount(0, text.length()) <= limit ? text
        : text.substring(0, text.offsetByCodePoints(0, limit - 1)) + "…";
  }

  /**
   * The text is chosen by the value as it is written without a format, not by what is left of it in a message that is too
   * long.
   */
  private String choose(Object value, String format) {
    String whole = new ValueFormat(zone, language, Integer.MAX_VALUE, Integer.MAX_VALUE).write(value, "");
    for (String option : format.split("\\|")) {
      String name = TelegramHtml.toPlainText(StringUtils.substringBefore(option, "=").strip());
      if (option.contains("=") && isLike(name, value, TelegramHtml.toPlainText(whole))) {
        return StringUtils.substringAfter(option, "=");
      }
    }
    return write(value, "");
  }

  private static boolean isLike(String name, Object value, String text) {
    boolean isSamePercent = value instanceof Percent percent && name.matches("\\d+(\\.\\d+)?%?")
        && new BigDecimal(StringUtils.removeEnd(name, "%")).compareTo(percent.toDecimal()) == 0;
    return isSamePercent || TextPattern.matches(name, text);
  }

  private static int getNumber(String format, int byDefault) {
    return format.isEmpty() ? byDefault : Integer.parseInt(format.strip());
  }

  private static String describe(Duration duration) {
    if (duration.toHours() > 0) {
      return duration.toHours() + "h " + duration.toMinutesPart() + "m";
    }
    return duration.toMinutes() > 0 ? duration.toMinutes() + "m " + duration.toSecondsPart() + "s"
        : duration.toSeconds() + "s";
  }
}
