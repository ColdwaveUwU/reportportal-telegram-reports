package com.epam.reportportal.extension.telegram.template;

/**
 * A number of tests in a launch.
 *
 * @param total the number of all the tests of the launch
 */
public record TestCount(int count, int total) implements Value {

  @Override
  public String write(String format, ValueFormat how) {
    ValueFormat.refuse(format);
    return String.valueOf(count);
  }

  @Override
  public boolean isNothing() {
    return count == 0;
  }
}
