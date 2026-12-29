package com.epam.reportportal.extension.telegram.condition;

import java.util.function.BinaryOperator;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * An arithmetic operator.
 */
enum Operator {
  PLUS(Level.SUM, "+", (left, right) -> left.toNumberBeside(right).plus(right.toNumberBeside(left))),
  MINUS(Level.SUM, "-", (left, right) -> left.toNumberBeside(right).plus(right.toNumberBeside(left).negate())),
  TIMES(Level.PRODUCT, "*", (left, right) -> left.toNumber().times(right.toNumber())),
  DIVIDE(Level.PRODUCT, "/", (left, right) -> left.toNumber().divide(right.toNumber()));

  static final Pattern OF_SUM = findAll(Level.SUM);
  static final Pattern OF_PRODUCT = findAll(Level.PRODUCT);

  /**
   * The priority of an operator: products are calculated before sums.
   */
  private enum Level {
    SUM, PRODUCT
  }

  private final Level level;
  private final String sign;
  private final BinaryOperator<Operand> action;

  Operator(Level level, String sign, BinaryOperator<Operand> action) {
    this.level = level;
    this.sign = sign;
    this.action = action;
  }

  private static Pattern findAll(Level level) {
    return Tokens.anyOf(Stream.of(values()).filter(operator -> operator.level == level).map(operator -> operator.sign));
  }

  /**
   * @param sign a match of {@link #OF_SUM} or {@link #OF_PRODUCT}
   */
  static Operator read(String sign) {
    return Stream.of(values()).filter(operator -> operator.sign.equals(sign)).findFirst().orElseThrow();
  }

  Operand apply(Operand left, Operand right) {
    return action.apply(left, right);
  }
}
