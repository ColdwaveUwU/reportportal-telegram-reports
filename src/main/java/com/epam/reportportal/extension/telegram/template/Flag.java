package com.epam.reportportal.extension.telegram.template;

/**
 * A yes-or-no value, such as {@code rerun}.
 */
public record Flag(boolean isOn) implements Value {

  @Override
  public String write(String format, ValueFormat how) {
    ValueFormat.refuse(format);
    return String.valueOf(isOn);
  }

  @Override
  public boolean isNothing() {
    return !isOn;
  }
}
