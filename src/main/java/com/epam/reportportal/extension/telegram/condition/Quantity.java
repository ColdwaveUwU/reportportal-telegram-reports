package com.epam.reportportal.extension.telegram.condition;

import com.epam.reportportal.extension.telegram.template.MistakeException;
import java.util.Optional;

/**
 * A number in a condition. The meaning of a percent and of a plain number depends on the other operand.
 *
 * @param text      the number as it is written, empty for a value of the launch or a result
 * @param value     NaN when the launch does not have the value
 * @param share     for a number of tests: their part of all the tests of the launch
 * @param total     for a number of tests: all the tests of the launch; NaN when the numbers are from different launches
 * @param isWritten whether the number comes only from the text of the condition
 */
record Quantity(Kind kind, String text, double value, double share, double total, boolean isWritten) implements Operand {

  private static final double PRECISION = 1e-12;

  /**
   * What a number measures. PERCENT keeps 10% as 0.1. PURE has no unit, for example a ratio.
   */
  enum Kind {
    TESTS, PERCENT, MEASURE, PURE;

    private static final double HUNDRED = 100;

    /**
     * Tells whether multiplying by this number keeps the meaning of the other one.
     */
    private boolean isFactor() {
      return this == PURE || this == PERCENT;
    }

    /**
     * @param written the number as it stands in the text
     */
    double toPart(double written) {
      return this == PERCENT ? written / HUNDRED : written;
    }
  }

  static Quantity ofTests(double count, double total) {
    return new Quantity(Kind.TESTS, "", count, total == 0 ? 0 : count / total, total, false);
  }

  static Quantity of(Kind kind, double value) {
    return new Quantity(kind, "", value, Double.NaN, Double.NaN, false);
  }

  /**
   * Creates a value the launch does not have. No comparison with it is met.
   */
  static Quantity ofNothing(Kind kind) {
    return of(kind, Double.NaN);
  }

  static Quantity ofWritten(Kind kind, String text, double number) {
    return new Quantity(kind, text, kind.toPart(number), Double.NaN, Double.NaN, true);
  }

  @Override
  public Quantity toNumber() {
    return this;
  }

  @Override
  public Quantity toNumberBeside(Operand other) {
    return this;
  }

  @Override
  public Optional<Texts> toTexts() {
    return isPlain() ? Optional.of(Texts.ofWrittenNumber(text)) : Optional.empty();
  }

  /**
   * Tells whether the number is written without a unit. It takes the unit of the other operand: next to a percent, 95 means
   * 95%.
   */
  private boolean isPlain() {
    return kind == Kind.PURE && isWritten;
  }

  boolean isZeroOrMissing() {
    return value == 0 || Double.isNaN(value);
  }

  Quantity negate() {
    return new Quantity(kind, text, -value, -share, total, isWritten);
  }

  Quantity plus(Quantity other) {
    if (kind == Kind.TESTS || other.kind == Kind.TESTS) {
      Quantity left = toTests(other.total);
      Quantity right = other.toTests(total);
      return new Quantity(Kind.TESTS, "", left.value + right.value, left.share + right.share,
          left.total == right.total ? left.total : Double.NaN, false);
    }
    Kind sum = getKindOfSum(other);
    return new Quantity(sum, "", getValueAs(sum) + other.getValueAs(sum), Double.NaN, Double.NaN,
        isWritten && other.isWritten);
  }

  /**
   * Converts an operand next to a number of tests. A percent becomes this part of all the tests of the launch, and a number
   * becomes a number of tests.
   */
  private Quantity toTests(double all) {
    if (kind == Kind.TESTS) {
      return this;
    }
    return ofTests(kind == Kind.PERCENT ? value * all : value, all);
  }

  private Kind getKindOfSum(Quantity other) {
    if (kind == other.kind || other.isPlain()) {
      return kind;
    }
    if (isPlain()) {
      return other.kind;
    }
    if (kind != Kind.MEASURE && other.kind != Kind.MEASURE) {
      return Kind.PURE;
    }
    if (kind == Kind.PERCENT || other.kind == Kind.PERCENT) {
      throw new MistakeException("it is not clear what the percent is a part of; to add 10% multiply by 110%");
    }
    return Kind.MEASURE;
  }

  private double getValueAs(Kind wanted) {
    return isPlain() ? wanted.toPart(value) : value;
  }

  Quantity times(Quantity other) {
    Quantity tests = kind == Kind.TESTS ? this : other;
    Quantity factor = tests == this ? other : this;
    return new Quantity(getKindOfProduct(other), "", value * other.value, tests.share * factor.value, tests.total,
        isWritten && other.isWritten);
  }

  private Kind getKindOfProduct(Quantity other) {
    if (kind.isFactor() != other.kind.isFactor()) {
      return kind.isFactor() ? other.kind : kind;
    }
    if (!kind.isFactor()) {
      return Kind.MEASURE;
    }
    if (kind == other.kind) {
      return kind;
    }
    return (kind == Kind.PERCENT ? this : other).isWritten ? Kind.PURE : Kind.PERCENT;
  }

  Quantity divide(Quantity other) {
    boolean isRatio = kind == other.kind && !other.isWritten;
    Kind result = other.kind.isFactor() ? kind : Kind.MEASURE;
    return new Quantity(isRatio ? Kind.PURE : result, "", value / other.value, share / other.value, total,
        isWritten && other.isWritten);
  }

  /**
   * A comparison is never met when the launch does not have one of the values.
   */
  boolean compare(Sign sign, Quantity other) {
    double left = getValueBeside(other);
    double right = other.getValueBeside(this);
    if (Double.isNaN(left) || Double.isNaN(right)) {
      return false;
    }
    boolean areEqual = left == right || Math.abs(left - right) < PRECISION * Math.max(1, Math.abs(left));
    return sign.isMetBy(areEqual ? 0 : Double.compare(left, right));
  }

  private double getValueBeside(Quantity other) {
    if (other.kind != Kind.PERCENT) {
      return value;
    }
    return switch (kind) {
      case TESTS -> share;
      case PERCENT, PURE -> getValueAs(Kind.PERCENT);
      case MEASURE ->
          throw new MistakeException("a percent is compared only with a number of tests, a ratio or a percent");
    };
  }
}
