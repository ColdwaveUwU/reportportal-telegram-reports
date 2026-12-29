package com.epam.reportportal.extension.telegram.template;

import com.epam.reportportal.extension.telegram.utils.TextPattern;

/**
 * A value of a launch for messages and conditions.
 */
public sealed interface Value permits Text, Flag, Time, Elapsed, Percent, TestCount, TestList, PlainNumber, Missing {

  /**
   * @param format the format from the template, may be empty
   * @param how    the limits, the time zone and the language
   * @return Telegram HTML
   * @throws RuntimeException when the format does not suit the value
   */
  String write(String format, ValueFormat how);

  /**
   * Tells whether the value counts as nothing: a template hides it, and a condition treats it as false.
   */
  boolean isNothing();

  /**
   * Tells whether an option of a format such as {@code PASSED=good} is for this value.
   *
   * @param name    the name in the option, may contain {@code *}
   * @param written the value written without a format
   */
  default boolean isCalled(String name, String written) {
    return TextPattern.matches(name, written);
  }
}
