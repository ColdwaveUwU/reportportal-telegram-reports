package com.epam.reportportal.extension.telegram.template;

/**
 * A value that the launch does not have. Its kind is known, so a mistake in a condition is found for every launch.
 */
public record Missing(Kind kind) implements Value {

  /**
   * How a condition uses the value.
   */
  public enum Kind {
    TEXT, TIME, TESTS, PERCENT, NUMBER
  }

  /**
   * @param value the same value of another launch
   */
  public static Missing like(Value value) {
    Kind kind = switch (value) {
      case Text text -> Kind.TEXT;
      case Flag flag -> Kind.TEXT;
      case Time time -> Kind.TIME;
      case TestCount count -> Kind.TESTS;
      case TestList list -> Kind.TESTS;
      case Percent percent -> Kind.PERCENT;
      case Elapsed elapsed -> Kind.NUMBER;
      case PlainNumber number -> Kind.NUMBER;
      case Missing missing -> missing.kind();
    };
    return new Missing(kind);
  }

  @Override
  public String write(String format, ValueFormat how) {
    return "";
  }

  @Override
  public boolean isNothing() {
    return true;
  }
}
