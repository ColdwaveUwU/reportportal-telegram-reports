package com.epam.reportportal.extension.telegram.utils;

import java.util.Locale;

/**
 * Matches a text with a pattern where {@code *} is any text, such as {@code release/*}. The case does not matter.
 */
public final class TextPattern {

  private TextPattern() {
  }

  /**
   * Finds the parts between the stars one after another without going back. So the time does not explode with many stars, as
   * it does in {@code PatternMatchUtils} of Spring.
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
