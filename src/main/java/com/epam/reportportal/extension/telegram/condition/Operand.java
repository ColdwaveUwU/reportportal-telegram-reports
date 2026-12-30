package com.epam.reportportal.extension.telegram.condition;

import com.epam.reportportal.extension.telegram.condition.Quantity.Kind;
import com.epam.reportportal.extension.telegram.template.Elapsed;
import com.epam.reportportal.extension.telegram.template.Flag;
import com.epam.reportportal.extension.telegram.template.Missing;
import com.epam.reportportal.extension.telegram.template.MistakeException;
import com.epam.reportportal.extension.telegram.template.Percent;
import com.epam.reportportal.extension.telegram.template.PlainNumber;
import com.epam.reportportal.extension.telegram.template.TestCount;
import com.epam.reportportal.extension.telegram.template.TestList;
import com.epam.reportportal.extension.telegram.template.Text;
import com.epam.reportportal.extension.telegram.template.Time;
import com.epam.reportportal.extension.telegram.template.Value;
import java.time.ZoneId;
import java.util.Optional;

/**
 * An operand of a comparison or of a calculation: a text, a number or a time.
 */
sealed interface Operand permits Texts, Quantity, Moment {

  double SECONDS_IN_MINUTE = 60;

  /**
   * A duration becomes a number of minutes.
   *
   * @param zone the time zone of the rule
   */
  static Operand of(Value value, ZoneId zone) {
    return switch (value) {
      case Text text -> Texts.ofLaunch(text.parts());
      case Flag flag -> Texts.ofLaunch(String.valueOf(flag.isOn()));
      case Time time -> new Moment(Optional.of(time.moment()), zone);
      case TestCount tests -> Quantity.ofTests(tests.count(), tests.total());
      case TestList list -> Quantity.ofTests(list.lines().size(), list.total());
      case Percent percent -> Quantity.of(Kind.PERCENT, percent.getPart());
      case Elapsed elapsed -> Quantity.of(Kind.MEASURE, elapsed.duration().toSeconds() / SECONDS_IN_MINUTE);
      case PlainNumber number -> Quantity.of(Kind.MEASURE, number.number().doubleValue());
      case Missing missing -> of(missing, zone);
    };
  }

  private static Operand of(Missing missing, ZoneId zone) {
    return switch (missing.kind()) {
      case TEXT -> Texts.ofLaunch("");
      case TIME -> new Moment(Optional.empty(), zone);
      case TESTS -> Quantity.ofNothing(Kind.TESTS);
      case PERCENT -> Quantity.ofNothing(Kind.PERCENT);
      case NUMBER -> Quantity.ofNothing(Kind.MEASURE);
    };
  }

  /**
   * @return the text as it stands in the condition or in the launch; empty for a calculated number
   */
  String text();

  /**
   * Tells whether the operand comes only from the text of the condition, not from the launch.
   */
  boolean isWritten();

  /**
   * @return a number the launch does not have, when a text of the launch is not a number
   * @throws MistakeException when a text of the condition is not a number
   */
  Quantity toNumber();

  /**
   * Reads the operand as a number for an operation with another operand. A text next to a percent is a number of percents.
   *
   * @throws MistakeException when a text of the condition is not a number
   */
  Quantity toNumberBeside(Operand other);

  /**
   * @return empty when the number cannot be compared as a text
   */
  Optional<Texts> toTexts();
}
