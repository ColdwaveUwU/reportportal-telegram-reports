package com.epam.reportportal.extension.telegram.template;

import java.time.Duration;
import org.apache.commons.lang3.time.DurationFormatUtils;

/**
 * A duration, such as the time a launch has taken.
 */
public record Elapsed(Duration duration) implements Value {

  @Override
  public String write(String format, ValueFormat how) {
    return format.isEmpty() ? describe() : DurationFormatUtils.formatDuration(duration.toMillis(), format);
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
