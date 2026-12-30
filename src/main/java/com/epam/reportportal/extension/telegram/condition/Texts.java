package com.epam.reportportal.extension.telegram.condition;

import com.epam.reportportal.extension.telegram.condition.Quantity.Kind;
import com.epam.reportportal.extension.telegram.template.MistakeException;
import com.epam.reportportal.extension.telegram.utils.TextPattern;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.commons.lang3.StringUtils;

/**
 * A text in a condition.
 *
 * @param all    one text, or all the values of an attribute; an empty text when the launch has no value
 * @param origin where the text comes from
 */
record Texts(List<String> all, Origin origin) implements Operand {

  /**
   * How many characters decide which text is greater. A version is much shorter, and a long text would take the processor.
   */
  private static final int COMPARED = 1000;
  private static final Pattern NUMBER = Pattern.compile("(-?\\d+)(?:[.,](\\d+))? *(%?)");

  /**
   * A number without quotes becomes a text when the other operand is a text.
   */
  private enum Origin {
    LAUNCH, WRITTEN, WRITTEN_NUMBER
  }

  static Texts ofLaunch(List<String> all) {
    return new Texts(all, Origin.LAUNCH);
  }

  static Texts ofLaunch(String text) {
    return ofLaunch(List.of(text));
  }

  static Texts ofWritten(String text) {
    return new Texts(List.of(text), Origin.WRITTEN);
  }

  static Texts ofWrittenNumber(String text) {
    return new Texts(List.of(text), Origin.WRITTEN_NUMBER);
  }

  static String quote(String text) {
    return MistakeException.quote(text);
  }

  @Override
  public String text() {
    return String.join(", ", all);
  }

  @Override
  public boolean isWritten() {
    return origin != Origin.LAUNCH;
  }

  @Override
  public Quantity toNumber() {
    return read(false);
  }

  @Override
  public Quantity toNumberBeside(Operand other) {
    return read(other instanceof Quantity number && number.kind() == Kind.PERCENT);
  }

  private Quantity read(boolean isPercent) {
    Matcher number = NUMBER.matcher(text().strip());
    if (!number.matches()) {
      if (isWritten()) {
        throw new MistakeException(quote(text()) + " is not a number");
      }
      return Quantity.ofNothing(Kind.PURE);
    }
    double value = Double.parseDouble(number.group(1) + "." + Objects.toString(number.group(2), "0"));
    Kind kind = isPercent || !number.group(3).isEmpty() ? Kind.PERCENT : Kind.PURE;
    return isWritten() ? Quantity.ofWritten(kind, text(), value) : Quantity.of(kind, kind.toPart(value));
  }

  @Override
  public Optional<Texts> toTexts() {
    return Optional.of(this);
  }

  /**
   * When an attribute has several values, one match with a written text is enough. Values of two launches are compared as a
   * whole. A written number does not match a value the launch does not have.
   */
  boolean compare(Sign sign, Texts other) {
    if (isWritten() && !other.isWritten()) {
      return other.compare(sign.turn(), this);
    }
    if (isMissingBeside(other) && (isWrittenNumber() || other.isWrittenNumber())) {
      return false;
    }
    return switch (sign) {
      case EQUAL -> hasOneLike(other);
      case NOT_EQUAL -> !hasOneLike(other);
      case LESS, AT_MOST, MORE, AT_LEAST -> hasOneInOrder(sign, other);
    };
  }

  private boolean isMissingBeside(Texts other) {
    return text().isEmpty() || other.text().isEmpty();
  }

  private boolean isWrittenNumber() {
    return origin == Origin.WRITTEN_NUMBER;
  }

  private boolean hasOneLike(Texts other) {
    return hasOne(other, text -> other.isWritten() ? TextPattern.matches(other.text(), text)
        : text.equals(toLowerCase(other.text())));
  }

  private boolean hasOneInOrder(Sign sign, Texts other) {
    String limit = shorten(toLowerCase(other.text()));
    return !isMissingBeside(other) && hasOne(other, text -> sign.isMetBy(Versions.compare(shorten(text), limit)));
  }

  private static String shorten(String text) {
    return StringUtils.truncate(text, COMPARED);
  }

  private boolean hasOne(Texts other, Predicate<String> condition) {
    return (other.isWritten() ? all : List.of(text())).stream().map(Texts::toLowerCase).anyMatch(condition);
  }

  private static String toLowerCase(String text) {
    return text.toLowerCase(Locale.ROOT);
  }
}
