package com.epam.reportportal.extension.telegram.template;

import static com.epam.reportportal.extension.telegram.utils.TelegramHtml.escape;

import com.epam.reportportal.extension.telegram.utils.TelegramHtml;
import com.epam.reportportal.extension.telegram.utils.TextPattern;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.time.DurationFormatUtils;

/**
 * Writes a value the way a template asks for after {@code |}:
 * <ul>
 * <li>{@code {status|PASSED=good|*=bad}} - a text for a value, {@code *} is anything, as in {@code release/*};</li>
 * <li>{@code {startTime|dd.MM.yyyy HH:mm Europe/Berlin}}, UTC without a zone, and {@code {duration|H:mm}};</li>
 * <li>{@code {newFailures.list|20}}, {@code {description|200}}, {@code {passingRate|0}} - at most so many tests, letters
 * or digits after the point.</li>
 * </ul>
 */
final class ValueFormat {

  private static final int LISTED_TESTS = 10;
  private static final int TEXT_LENGTH = 1970;
  private static final int PERCENT_DIGITS = 1;
  private static final Pattern WITH_ZONE = Pattern.compile("(.+) (UTC|GMT[+-]\\d+|[A-Z][a-z]\\w*/[\\w/+-]+)");

  private ValueFormat() {
  }

  /**
   * @param format may be empty
   * @return Telegram HTML; what the format itself adds is taken as it is
   * @throws RuntimeException when the format does not suit the value
   */
  static String write(Object value, String format) {
    if (format.contains("=")) {
      return choose(value, format);
    }
    if (value instanceof Instant time && !format.isEmpty()) {
      Matcher zoned = WITH_ZONE.matcher(format);
      boolean hasZone = zoned.matches();
      return DateTimeFormatter.ofPattern(hasZone ? zoned.group(1) : format, Locale.ENGLISH)
          .withZone(ZoneId.of(hasZone ? zoned.group(2) : "UTC")).format(time);
    }
    if (value instanceof Duration duration) {
      return format.isEmpty() ? describe(duration) : DurationFormatUtils.formatDuration(duration.toMillis(), format);
    }
    if (value instanceof Percent percent) {
      return percent.format(getNumber(format, PERCENT_DIGITS));
    }
    if (value instanceof List<?> lines) {
      int limit = getNumber(format, LISTED_TESTS);
      String shown = lines.stream().limit(limit).map(String::valueOf).collect(Collectors.joining("\n"));
      return lines.size() > limit ? shown + "\n… +" + (lines.size() - limit) : shown;
    }
    String text = String.valueOf(value);
    if (text.isEmpty() || (format.isEmpty() && text.length() <= TEXT_LENGTH)) {
      return escape(text);
    }
    if (!(value instanceof String)) {
      throw new IllegalArgumentException(format);
    }
    return escape(cut(text, getNumber(format, TEXT_LENGTH)));
  }

  /**
   * Counts whole characters: a half of an emoji makes Telegram refuse the message.
   */
  private static String cut(String text, int limit) {
    return text.codePointCount(0, text.length()) <= limit ? text
        : text.substring(0, text.offsetByCodePoints(0, limit - 1)) + "…";
  }

  private static String choose(Object value, String format) {
    String written = write(value, "");
    for (String option : format.split("\\|")) {
      String name = TelegramHtml.toPlainText(StringUtils.substringBefore(option, "=").strip());
      if (option.contains("=") && isLike(name, value, TelegramHtml.toPlainText(written))) {
        return StringUtils.substringAfter(option, "=");
      }
    }
    return written;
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
