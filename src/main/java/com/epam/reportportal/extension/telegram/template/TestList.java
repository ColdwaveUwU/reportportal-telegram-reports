package com.epam.reportportal.extension.telegram.template;

import java.util.List;
import java.util.stream.Collectors;

/**
 * The lines of several tests.
 *
 * @param lines Telegram HTML, one line for each test
 * @param total the number of all the tests of the launch
 */
public record TestList(List<String> lines, int total) implements Value {

  private static final int LISTED = 10;

  @Override
  public String write(String format, ValueFormat how) {
    int limit = Math.min(how.tests(), ValueFormat.readNumber(format, LISTED));
    String shown = lines.stream().limit(limit).collect(Collectors.joining("\n"));
    return lines.size() > limit ? shown + "\n… +" + (lines.size() - limit) : shown;
  }

  @Override
  public boolean isNothing() {
    return lines.isEmpty();
  }
}
