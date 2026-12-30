package com.epam.reportportal.extension.telegram.template;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Remembers what the formats with a choice put in place of the values. A template may ask for the same hundreds of times, a
 * list of failures is long, and a message is written again and again until it is short enough.
 */
public final class Choices {

  /**
   * A value by its key and a format of the template.
   */
  private record Asked(String key, String format) {

  }

  private final Map<String, String> wholes = new HashMap<>();
  private final Map<Asked, Optional<String>> chosen = new HashMap<>();

  /**
   * @param format has a choice, see {@link ValueFormat#hasChoice}
   * @return the text in place of the value; empty when no option matches
   */
  public Optional<String> choose(String key, String format, Value value, ValueFormat how) {
    return chosen.computeIfAbsent(new Asked(key, format), asked -> ValueFormat.choose(value,
        wholes.computeIfAbsent(key, name -> how.describe(value)), format));
  }
}
