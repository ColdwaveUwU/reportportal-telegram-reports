package com.epam.reportportal.extension.telegram.condition;

import java.math.BigInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.commons.lang3.CharUtils;

/**
 * Compares texts as versions, so 10.9 goes before 10.10. Digits are compared as numbers, all the rest as text.
 */
final class Versions {

  private static final Pattern PART = Pattern.compile("\\d+|\\D+");

  private Versions() {
  }

  /**
   * @return the same as {@link Comparable#compareTo}
   */
  static int compare(String first, String second) {
    Matcher left = PART.matcher(first);
    Matcher right = PART.matcher(second);
    boolean hasLeft = left.find();
    boolean hasRight = right.find();
    while (hasLeft && hasRight) {
      int order = compareParts(left.group(), right.group());
      if (order != 0) {
        return order;
      }
      hasLeft = left.find();
      hasRight = right.find();
    }
    return Boolean.compare(hasLeft, hasRight);
  }

  private static int compareParts(String first, String second) {
    return isNumber(first) && isNumber(second) ? new BigInteger(first).compareTo(new BigInteger(second))
        : first.compareTo(second);
  }

  /**
   * Checks for ASCII digits only. The pattern above treats digits of other scripts as letters, so this method must do the
   * same.
   */
  private static boolean isNumber(String part) {
    return CharUtils.isAsciiNumeric(part.charAt(0));
  }
}
