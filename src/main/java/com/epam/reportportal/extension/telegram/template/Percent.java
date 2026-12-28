package com.epam.reportportal.extension.telegram.template;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Which part of a whole number a number is. It is written rounded down: 99.99% of passed tests is not all of them.
 */
public record Percent(int number, int whole) {

  private static final int MAX_DIGITS = 10;

  /**
   * @return 1 for all of the whole
   */
  public double getPart() {
    return (double) number / whole;
  }

  String format(int digits) {
    if (digits < 0 || digits > MAX_DIGITS) {
      throw new IllegalArgumentException(digits + " digits");
    }
    return toDecimal(digits).toPlainString() + "%";
  }

  /**
   * @return the number of percents as exactly as it is written at most
   */
  BigDecimal toDecimal() {
    return toDecimal(MAX_DIGITS);
  }

  private BigDecimal toDecimal(int digits) {
    return BigDecimal.valueOf(100L * number).divide(BigDecimal.valueOf(whole), digits, RoundingMode.FLOOR);
  }

  @Override
  public String toString() {
    return format(1);
  }
}
