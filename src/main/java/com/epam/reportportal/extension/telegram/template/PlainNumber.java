package com.epam.reportportal.extension.telegram.template;

/**
 * A number that does not count tests, such as the number of a launch.
 */
public record PlainNumber(Number number) implements Value {

  @Override
  public String write(String format, ValueFormat how) {
    ValueFormat.refuse(format);
    return String.valueOf(number);
  }

  @Override
  public boolean isNothing() {
    return number.doubleValue() == 0;
  }
}
