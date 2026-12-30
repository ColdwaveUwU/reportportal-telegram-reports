package com.epam.reportportal.extension.telegram.condition;

import java.util.List;
import java.util.function.IntPredicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * A comparison sign.
 */
enum Sign {
  LESS(order -> order < 0, "<"),
  AT_MOST(order -> order <= 0, "<="),
  MORE(order -> order > 0, ">"),
  AT_LEAST(order -> order >= 0, ">="),
  EQUAL(order -> order == 0, "=", "=="),
  NOT_EQUAL(order -> order != 0, "!=");

  static final Pattern ANY = Tokens.anyOf(Stream.of(values()).flatMap(sign -> sign.written.stream()));

  private final IntPredicate order;
  private final List<String> written;

  Sign(IntPredicate order, String... written) {
    this.order = order;
    this.written = List.of(written);
  }

  /**
   * @return all the signs for a message to the user
   */
  static String list() {
    return Stream.of(values()).map(sign -> sign.written.getFirst()).collect(Collectors.joining(" "));
  }

  /**
   * @param text a match of {@link #ANY}
   */
  static Sign read(String text) {
    return Stream.of(values()).filter(sign -> sign.written.contains(text)).findFirst().orElseThrow();
  }

  /**
   * @param result of comparing the left operand with the right one, like {@link Comparable#compareTo}
   */
  boolean isMetBy(int result) {
    return order.test(result);
  }

  /**
   * @return the sign for swapped operands: {@code a < b} is the same as {@code b > a}
   */
  Sign turn() {
    return switch (this) {
      case LESS -> MORE;
      case AT_MOST -> AT_LEAST;
      case MORE -> LESS;
      case AT_LEAST -> AT_MOST;
      case EQUAL, NOT_EQUAL -> this;
    };
  }
}
