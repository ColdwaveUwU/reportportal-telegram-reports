package com.epam.reportportal.extension.telegram.utils;

import java.util.Locale;

/**
 * A text with {@code *} in place of anything, such as {@code release/*}.
 */
public final class TextPattern {

  private TextPattern() {
  }

  /**
   * Finds the parts between the stars one after another and never goes back, so the time does not grow with their number,
   * as it does in {@code PatternMatchUtils} of Spring. Letters of both cases are the same.
   */
  public static boolean matches(String pattern, String text) {
    String[] parts = pattern.toLowerCase(Locale.ROOT).split("\\*", -1);
    String left = text.toLowerCase(Locale.ROOT);
    if (parts.length == 1) {
      return left.equals(parts[0]);
    }
    if (!left.startsWith(parts[0])) {
      return false;
    }
    int position = parts[0].length();
    for (int index = 1; index < parts.length - 1; index++) {
      int found = left.indexOf(parts[index], position);
      if (found < 0) {
        return false;
      }
      position = found + parts[index].length();
    }
    return left.substring(position).endsWith(parts[parts.length - 1]);
  }
}
