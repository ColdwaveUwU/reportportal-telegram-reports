package com.epam.reportportal.extension.telegram.template;

import java.util.List;

/**
 * The lines of several tests.
 *
 * @param lines Telegram HTML, one line for each test
 * @param total the number of all the tests of the launch
 */
public record TestList(List<String> lines, int total) implements Value {

  private static final int LISTED = 10;

  /**
   * Stops when the list alone makes a message overfull: the rest of it would not be used.
   */
  @Override
  public String write(String format, ValueFormat how) {
    int limit = Math.min(how.tests(), ValueFormat.readNumber(format, LISTED));
    StringBuilder shown = new StringBuilder();
    for (String line : lines.subList(0, Math.min(limit, lines.size()))) {
      if (MessageRenderer.isOverfull(shown)) {
        return shown.toString();
      }
      shown.append(shown.isEmpty() ? "" : "\n").append(line);
    }
    return lines.size() > limit ? shown + "\n… +" + (lines.size() - limit) : shown.toString();
  }

  @Override
  public boolean isNothing() {
    return lines.isEmpty();
  }
}
