package com.epam.reportportal.extension.telegram.condition;

import com.epam.reportportal.extension.telegram.launch.LaunchValues;
import com.epam.reportportal.extension.telegram.template.MistakeException;
import java.util.List;
import java.util.Optional;

/**
 * A node of a parsed condition. Both sides of {@code and} and {@code or} are always evaluated. So a mistake in a condition
 * is found whatever values the launch has.
 */
sealed interface Expression {

  /**
   * @throws MistakeException when the condition has a mistake; the message explains it
   */
  boolean isMet(LaunchValues values);

  /**
   * Evaluates the node as a side of a comparison or a sum.
   *
   * @throws MistakeException when the node is not a value, or it has a mistake
   */
  default Operand count(LaunchValues values) {
    throw new MistakeException("a comparison is no number; use and, or, not");
  }

  /**
   * A value of the launch by its key.
   */
  record LaunchValue(String key) implements Expression {

    @Override
    public boolean isMet(LaunchValues values) {
      return !values.getKnown(key).isNothing();
    }

    @Override
    public Operand count(LaunchValues values) {
      return Operand.of(values.getKnown(key), values.getStyle().zone());
    }
  }

  /**
   * A text or a number written in the condition itself.
   */
  record Written(Operand operand) implements Expression {

    @Override
    public boolean isMet(LaunchValues values) {
      throw comparedWithNothing(operand);
    }

    @Override
    public Operand count(LaunchValues values) {
      return operand;
    }
  }

  /**
   * A sum or a product, calculated from left to right.
   */
  record Calculation(Expression first, List<Step> steps) implements Expression {

    /**
     * Applies an operator to the result of the previous steps.
     */
    record Step(Operator operator, Expression second) {

    }

    @Override
    public boolean isMet(LaunchValues values) {
      Operand result = count(values);
      if (result.isWritten()) {
        throw comparedWithNothing(result);
      }
      return !result.toNumber().isZeroOrMissing();
    }

    @Override
    public Operand count(LaunchValues values) {
      Operand result = first.count(values);
      for (Step step : steps) {
        result = step.operator().apply(result, step.second().count(values));
      }
      return result;
    }
  }

  /**
   * Two operands with a comparison sign between them.
   */
  record Comparison(Expression left, Sign sign, Expression right) implements Expression {

    @Override
    public boolean isMet(LaunchValues values) {
      Operand first = left.count(values);
      Operand second = right.count(values);
      return compareTimes(first, second).orElseGet(() -> compare(first, second));
    }

    private Optional<Boolean> compareTimes(Operand first, Operand second) {
      if (first instanceof Moment moment) {
        return moment.compare(sign, second);
      }
      return second instanceof Moment moment ? moment.compare(sign.turn(), first) : Optional.empty();
    }

    private boolean compare(Operand first, Operand second) {
      Optional<Texts> one = first.toTexts();
      Optional<Texts> other = second.toTexts();
      boolean areNumbers = first instanceof Quantity && second instanceof Quantity;
      if (!areNumbers && one.isPresent() && other.isPresent()) {
        return one.get().compare(sign, other.get());
      }
      return first.toNumberBeside(second).compare(sign, second.toNumberBeside(first));
    }
  }

  /**
   * The negation, {@code not}.
   */
  record Not(Expression denied) implements Expression {

    @Override
    public boolean isMet(LaunchValues values) {
      return !denied.isMet(values);
    }
  }

  /**
   * The conjunction, {@code and}. It is met when it has no parts.
   */
  record All(List<Expression> parts) implements Expression {

    @Override
    public boolean isMet(LaunchValues values) {
      return !parts.stream().map(part -> part.isMet(values)).toList().contains(false);
    }
  }

  /**
   * The disjunction, {@code or}.
   */
  record Any(List<Expression> parts) implements Expression {

    @Override
    public boolean isMet(LaunchValues values) {
      return parts.stream().map(part -> part.isMet(values)).toList().contains(true);
    }
  }

  private static MistakeException comparedWithNothing(Operand operand) {
    return new MistakeException((operand.text().isEmpty() ? "a number" : Texts.quote(operand.text()))
        + " is compared with nothing; the value and the sign go before each");
  }
}
