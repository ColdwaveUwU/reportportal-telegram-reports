package com.epam.reportportal.extension.telegram.template;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.apache.commons.lang3.StringUtils;

/**
 * A part of a whole number. It is always rounded down: 99.99% of passed tests must not look like all of them.
 */
public record Percent(int number, int whole) implements Value {

  private static final int DIGITS = 1;
  private static final int MAX_DIGITS = 10;

  /**
   * @return a number from 0 to 1
   */
  public double getPart() {
    return (double) number / whole;
  }

  @Override
  public String write(String format, ValueFormat how) {
    int digits = ValueFormat.readNumber(format, DIGITS);
    if (digits < 0 || digits > MAX_DIGITS) {
      throw new IllegalArgumentException(digits + " digits");
    }
    return toDecimal(digits).toPlainString() + "%";
  }

  private BigDecimal toDecimal(int digits) {
    return BigDecimal.valueOf(100L * number).divide(BigDecimal.valueOf(whole), digits, RoundingMode.FLOOR);
  }

  /**
   * 1 of 2000 is written as {@code 0.0%}, but it is not nothing.
   */
  @Override
  public boolean isNothing() {
    return number == 0;
  }

  /**
   * Compares a number with the exact percent, not with the written one. So 99.99% does not match 100.
   */
  @Override
  public boolean isCalled(String name, String written) {
    boolean isSame = name.matches("\\d+(\\.\\d+)?%?")
        && new BigDecimal(StringUtils.removeEnd(name, "%")).compareTo(toDecimal(MAX_DIGITS)) == 0;
    return isSame || Value.super.isCalled(name, written);
  }
}
