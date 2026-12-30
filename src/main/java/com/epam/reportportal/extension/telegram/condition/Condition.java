package com.epam.reportportal.extension.telegram.condition;

import com.epam.reportportal.extension.telegram.launch.LaunchValues;
import com.epam.reportportal.extension.telegram.template.MistakeException;
import java.util.List;
import java.util.Set;

/**
 * A condition of a rule, for example:
 * <ul>
 * <li>{@code {passingRate} < 95 and {newFailures} > 0} - comparisons, {@code and}, {@code or}, {@code not}, brackets;</li>
 * <li>{@code {statistics$defects$product_bug$total} > 10%} - a number of tests is compared with a part of all the tests of
 * the same launch;</li>
 * <li>{@code {duration} > {previous.duration} * 120%} - {@code + - * /}, where 120% is 1.2. A ratio of two values can be
 * compared with a percent too;</li>
 * <li>{@code {attributes.branch} = release/*} - a text, where {@code *} matches anything. A text with spaces needs quotes.
 * When an attribute has several values, one match is enough;</li>
 * <li>{@code {attributes.version} >= 10.1} - an attribute is always a text. Texts are ordered as versions: 10.9 goes before
 * 10.10;</li>
 * <li>{@code not {previous.number}} - a value alone is true when it is not empty, zero or false.</li>
 * </ul>
 *
 * When the launch does not have a value, a comparison of this value with a number is false. A duration is a number of
 * minutes.
 */
public final class Condition {

  /**
   * Many times more than a condition needs, as much as a template may have. The time to check it grows with its length.
   */
  private static final int LONGEST = 20_000;
  private static final Condition NONE = new Condition(new Expression.All(List.of()), Set.of());

  private final Expression expression;
  private final Set<String> keys;

  /**
   * @param keys the keys of all the values in the condition
   */
  Condition(Expression expression, Set<String> keys) {
    this.expression = expression;
    this.keys = keys;
  }

  /**
   * @param text a blank text is a condition that every launch meets
   * @throws MistakeException when the condition cannot be parsed or is too long; the message explains why
   */
  public static Condition parse(String text) {
    if (text.length() > LONGEST) {
      throw new MistakeException("the condition is longer than " + LONGEST + " characters");
    }
    return text.isBlank() ? NONE : ConditionParser.parse(text);
  }

  /**
   * When the comparison with the previous launch has failed, a condition that uses it is met. An extra message is noticed, a
   * missing one is not.
   *
   * @throws MistakeException when the condition has a mistake, whatever values the launch has
   */
  public boolean isMet(LaunchValues values) {
    boolean isMet = expression.isMet(values);
    return isMet || keys.stream().anyMatch(values::isLost);
  }
}
