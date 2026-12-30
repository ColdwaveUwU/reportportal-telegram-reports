package com.epam.reportportal.extension.telegram.template;

import java.time.Duration;
import java.util.regex.Pattern;
import org.apache.commons.lang3.time.DurationFormatUtils;

/**
 * A duration, such as the time a launch has taken.
 */
public record Elapsed(Duration duration) implements Value {

  private static final Pattern LETTERS = Pattern.compile("[a-zA-Z]+");
  /**
   * Letters outside quotes: the parts of the duration from the longest to the shortest, or a word without their letters.
   */
  private static final Pattern PART = Pattern.compile("d*(H+h?)?m{0,2}s{0,2}|[a-zA-Z&&[^dHmsyMS]]+");
  private static final Pattern FRACTION = Pattern.compile("(?<=s)[.,]S+");
  private static final Pattern QUOTED = Pattern.compile("'[^']*'");

  /**
   * {@link DurationFormatUtils} reads letters inside words too and gives a wrong number without an error.
   *
   * @throws IllegalArgumentException when the format has other parts than days, hours, minutes and seconds
   */
  @Override
  public String write(String format, ValueFormat how) {
    if (format.isEmpty()) {
      return describe();
    }
    String letters = FRACTION.matcher(QUOTED.matcher(format).replaceAll("''")).replaceAll("");
    if (LETTERS.matcher(letters).results().anyMatch(run -> !PART.matcher(run.group()).matches())
        || letters.contains("h") && !letters.contains("H")) {
      throw new IllegalArgumentException(format);
    }
    return DurationFormatUtils.formatDuration(duration.toMillis(), format);
  }

  private String describe() {
    if (duration.toHours() > 0) {
      return duration.toHours() + "h " + duration.toMinutesPart() + "m";
    }
    return duration.toMinutes() > 0 ? duration.toMinutes() + "m " + duration.toSecondsPart() + "s"
        : duration.toSeconds() + "s";
  }

  @Override
  public boolean isNothing() {
    return duration.toSeconds() == 0;
  }
}
