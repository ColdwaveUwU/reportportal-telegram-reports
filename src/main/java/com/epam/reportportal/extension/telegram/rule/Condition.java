package com.epam.reportportal.extension.telegram.rule;

import com.epam.reportportal.extension.telegram.template.LaunchValues;
import com.epam.reportportal.extension.telegram.template.Percent;
import com.epam.reportportal.extension.telegram.utils.TextPattern;
import java.math.BigInteger;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.apache.commons.lang3.StringUtils;

/**
 * Tells whether a launch meets a condition. It is written with the keys of a message template:
 * <ul>
 * <li>{@code {passingRate} < 95 and {newFailures} > 0} - comparisons, {@code and}, {@code or}, {@code not}, brackets;</li>
 * <li>{@code {statistics$defects$product_bug$total} > 10%} - a percent beside a number of tests is a part of all the
 * tests of the same launch;</li>
 * <li>{@code {duration} > {previous.duration} * 120%} - {@code + - * /}, where a percent is a hundredth part; a ratio of
 * two values is compared with a percent as well;</li>
 * <li>{@code {attributes.branch} = release/*} - a text, where {@code *} is anything; one with spaces goes in quotes. Of
 * several values of an attribute one is enough;</li>
 * <li>{@code {attributes.version} >= 10.1} - an attribute is a text even when it looks like a number, and texts go in the
 * order of versions, 10.9 before 10.10;</li>
 * <li>{@code not {previous.number}} - a value alone: it is neither empty nor zero.</li>
 * </ul>
 * A number is not compared with a value the launch does not have: such a comparison is not met. A duration is counted in
 * minutes. When the launch could not be compared with the previous one, a condition with a value of the comparison is met:
 * a needless message is seen, a missing one is not.
 */
public final class Condition {

  private static final Pattern OR = Pattern.compile("(?i)or\\b|\\|\\|");
  private static final Pattern AND = Pattern.compile("(?i)and\\b|&&");
  private static final Pattern NOT = Pattern.compile("(?i)not\\b|!(?!=)");
  private static final Pattern COMPARISON = Pattern.compile("[<>]=?|!=|==?");
  private static final Pattern SUM = Pattern.compile("[+-]");
  private static final Pattern PRODUCT = Pattern.compile("[*/]");
  private static final Pattern OPEN = Pattern.compile("\\(");
  private static final Pattern CLOSE = Pattern.compile("\\)");
  private static final Pattern KEY = Pattern.compile("\\$?\\{[^{}]+}");
  private static final Pattern QUOTED = Pattern.compile("'[^']*'|\"[^\"]*\"");
  private static final Pattern WORD = Pattern.compile("[\\p{L}\\d_*][\\p{L}\\d_.:/*-]*");

  /**
   * A number that is not the beginning of a text, such as {@code 10.0.5}, {@code 2026-12-27} or {@code 10*}. A sign
   * before a value or a bracket is a sign, and so is a star before another number.
   */
  private static final Pattern NUMBER = Pattern.compile(
      "-?\\d+([.,]\\d+)?( *%|(?![\\p{L}\\d_.:]|[/-](?! *[{($])|\\*(?! *[\\d{($-])))");
  private static final Pattern NUMBER_AS_TEXT = Pattern.compile("(-?\\d+)(?:[.,](\\d+))? *(%?)");
  private static final Pattern PART_OF_VERSION = Pattern.compile("\\d+|\\D+");

  private static final String TOTAL = "statistics$executions$total";
  private static final String PREVIOUS = "previous.";
  private static final Pattern TESTS_KEY = Pattern.compile("statistics[$.].*|newFailures(\\.list)?|fixed");
  private static final Map<String, String> SIGNS_FROM_THE_RIGHT = Map.of("<", ">", "<=", ">=", ">", "<", ">=", "<=");
  private static final double PRECISION = 1e-12;
  private static final int MAX_DEPTH = 100;

  /**
   * What an operand is: a percent and a number written alone have another meaning beside some of them. A percent is kept
   * as a hundredth part, PURE is a number of nothing in particular, a ratio for one.
   */
  private enum Kind {
    TRUTH, TEXT, TESTS, PERCENT, MEASURE, PURE
  }

  /**
   * @param texts     one, or every value of an attribute; an empty one is for what the launch does not have
   * @param value     not a number for a text and for what the launch does not have
   * @param share     which part of all the tests of their launch the tests are
   * @param total     how many tests that launch has; not a number when the tests are of two launches
   * @param isWritten in the condition itself, unlike a value of the launch
   */
  private record Operand(Kind kind, List<String> texts, double value, double share, double total, boolean isWritten) {

    static Operand ofText(String text) {
      return new Operand(Kind.TEXT, List.of(text), Double.NaN, Double.NaN, Double.NaN, true);
    }

    static Operand ofNumber(Kind kind, String text, double value, boolean isWritten) {
      return new Operand(kind, List.of(text), value, Double.NaN, Double.NaN, isWritten);
    }

    static Operand ofTests(double count, double total) {
      return new Operand(Kind.TESTS, List.of(""), count, total == 0 ? 0 : count / total, total, false);
    }

    String text() {
      return String.join(", ", texts);
    }
  }

  private final String condition;
  private final LaunchValues values;
  private int position;
  private int depth;
  private boolean hasLostValue;

  private Condition(String condition, LaunchValues values) {
    this.condition = condition.strip();
    this.values = values;
  }

  /**
   * @param condition is met when it is blank
   * @throws IllegalArgumentException when the condition cannot be read; the message says why
   */
  public static boolean isMet(String condition, LaunchValues values) {
    if (condition.isBlank()) {
      return true;
    }
    Condition read = new Condition(condition, values);
    boolean isMet = isTrue(read.readOr());
    if (read.position < read.condition.length()) {
      throw new IllegalArgumentException(quote(read.condition.substring(read.position))
          + " is not understood; a text with spaces goes in quotes");
    }
    return isMet || read.hasLostValue;
  }

  private Operand readOr() {
    Operand left = readAnd();
    while (take(OR) != null) {
      left = toTruth(isTrue(left) | isTrue(readAnd()));
    }
    return left;
  }

  private Operand readAnd() {
    Operand left = readNot();
    while (take(AND) != null) {
      left = toTruth(isTrue(left) & isTrue(readNot()));
    }
    return left;
  }

  private Operand readNot() {
    if (take(NOT) == null) {
      return readComparison();
    }
    goDeeper();
    Operand denied = readNot();
    depth--;
    return toTruth(!isTrue(denied));
  }

  private void goDeeper() {
    if (++depth > MAX_DEPTH) {
      throw new IllegalArgumentException("there are too many brackets");
    }
  }

  private Operand readComparison() {
    Operand left = readSum();
    String sign = take(COMPARISON);
    return sign == null ? left : toTruth(compare(left, sign, readSum()));
  }

  private Operand readSum() {
    Operand left = readProduct();
    for (String sign = take(SUM); sign != null; sign = take(SUM)) {
      left = add(left, "+".equals(sign) ? 1 : -1, readProduct());
    }
    return left;
  }

  private Operand readProduct() {
    Operand left = readValue();
    for (String sign = take(PRODUCT); sign != null; sign = take(PRODUCT)) {
      left = "*".equals(sign) ? multiply(left, readValue()) : divide(left, readValue());
    }
    return left;
  }

  private Operand readValue() {
    if (take(OPEN) != null) {
      goDeeper();
      Operand inside = readOr();
      if (take(CLOSE) == null) {
        throw new IllegalArgumentException("a bracket is not closed");
      }
      depth--;
      return inside;
    }
    String text = take(KEY);
    if (text != null) {
      return readLaunch(StringUtils.strip(text, "${} "));
    }
    text = take(NUMBER);
    if (text != null) {
      return toNumber(Operand.ofText(text), Kind.PURE);
    }
    text = take(QUOTED);
    if (text != null) {
      return Operand.ofText(text.substring(1, text.length() - 1));
    }
    text = take(WORD);
    if (text != null) {
      return Operand.ofText(text);
    }
    throw new IllegalArgumentException(position == condition.length() ? "a value is missing at the end"
        : "a value is expected at " + quote(condition.substring(position)));
  }

  /**
   * @return the token when it is next, null otherwise
   */
  private String take(Pattern token) {
    Matcher next = token.matcher(condition).region(position, condition.length());
    if (!next.lookingAt()) {
      return null;
    }
    position = next.end();
    while (position < condition.length() && Character.isWhitespace(condition.charAt(position))) {
      position++;
    }
    return next.group();
  }

  private Operand readLaunch(String key) {
    Object value = values.getKnown(key);
    hasLostValue |= values.isLost(key);
    String name = StringUtils.removeStart(key, PREVIOUS);
    if (value instanceof Percent percent) {
      return Operand.ofNumber(Kind.PERCENT, "", percent.getPart(), false);
    }
    if (value instanceof Duration duration) {
      return Operand.ofNumber(Kind.MEASURE, "", duration.toSeconds() / 60.0, false);
    }
    if (value instanceof List<?> || value instanceof Integer) {
      double count = value instanceof List<?> tests ? tests.size() : (Integer) value;
      Object total = values.getKnown(StringUtils.removeEnd(key, name) + TOTAL);
      return Operand.ofTests(count, total instanceof Integer number ? number : Double.NaN);
    }
    if (value instanceof Number number) {
      return Operand.ofNumber(Kind.MEASURE, "", number.doubleValue(), false);
    }
    List<String> several = values.getAttributeValues(key);
    return new Operand("".equals(value) ? getKindOfMissing(name) : Kind.TEXT,
        several.isEmpty() ? List.of(value.toString()) : several, Double.NaN, Double.NaN, Double.NaN, false);
  }

  /**
   * A mistake in a condition is named whatever the launch has.
   */
  private static Kind getKindOfMissing(String name) {
    if (TESTS_KEY.matcher(name).matches()) {
      return Kind.TESTS;
    }
    return switch (name) {
      case "passingRate" -> Kind.PERCENT;
      case "duration", "approximateDuration" -> Kind.MEASURE;
      default -> Kind.TEXT;
    };
  }

  private static Operand toTruth(boolean isMet) {
    return Operand.ofNumber(Kind.TRUTH, "", isMet ? 1 : 0, false);
  }

  private static boolean isTrue(Operand operand) {
    if (operand.isWritten()) {
      throw new IllegalArgumentException((operand.text().isEmpty() ? "a number" : quote(operand.text()))
          + " is compared with nothing; the value and the sign go before each");
    }
    return operand.kind() == Kind.TEXT ? !operand.text().isBlank() && !"false".equalsIgnoreCase(operand.text())
        : operand.value() != 0 && !Double.isNaN(operand.value());
  }

  /**
   * Reads a text as a number.
   *
   * @param beside what it is used with: beside a percent it is a percent
   */
  private static Operand toNumber(Operand operand, Kind beside) {
    if (operand.kind() == Kind.TRUTH) {
      throw new IllegalArgumentException("a comparison is no number; use and, or, not");
    }
    if (operand.kind() != Kind.TEXT) {
      return operand;
    }
    Matcher number = NUMBER_AS_TEXT.matcher(operand.text().strip());
    if (!number.matches()) {
      if (operand.isWritten()) {
        throw new IllegalArgumentException(quote(operand.text()) + " is not a number");
      }
      return Operand.ofNumber(Kind.PURE, "", Double.NaN, false);
    }
    double value = Double.parseDouble(number.group(1) + "." + StringUtils.defaultString(number.group(2), "0"));
    boolean isPercent = !number.group(3).isEmpty() || (beside == Kind.PERCENT && !operand.isWritten());
    return Operand.ofNumber(isPercent ? Kind.PERCENT : Kind.PURE, operand.text(), isPercent ? value / 100 : value,
        operand.isWritten());
  }

  private static Operand add(Operand first, int direction, Operand second) {
    Operand left = toNumber(first, second.kind());
    Operand right = toNumber(second, first.kind());
    boolean isWritten = left.isWritten() && right.isWritten();
    if (left.kind() == Kind.TESTS || right.kind() == Kind.TESTS) {
      Operand tests = toTests(left, right.total());
      Operand others = toTests(right, left.total());
      return new Operand(Kind.TESTS, List.of(""), tests.value() + direction * others.value(),
          tests.share() + direction * others.share(), tests.total() == others.total() ? tests.total() : Double.NaN, false);
    }
    Kind kind = getKindOfSum(left, right);
    return Operand.ofNumber(kind, "", getValue(left, kind) + direction * getValue(right, kind), isWritten);
  }

  /**
   * Beside a number of tests a percent is that part of all the tests of their launch, and a number is so many tests.
   */
  private static Operand toTests(Operand operand, double total) {
    if (operand.kind() == Kind.TESTS) {
      return operand;
    }
    return Operand.ofTests(operand.kind() == Kind.PERCENT ? operand.value() * total : operand.value(), total);
  }

  private static Kind getKindOfSum(Operand left, Operand right) {
    if (left.kind() == right.kind() || isPlain(right)) {
      return left.kind();
    }
    if (isPlain(left)) {
      return right.kind();
    }
    if (left.kind() == Kind.MEASURE || right.kind() == Kind.MEASURE) {
      if (left.kind() == Kind.PERCENT || right.kind() == Kind.PERCENT) {
        throw new IllegalArgumentException("it is not clear what the percent is a part of; to add 10% multiply by 110%");
      }
      return Kind.MEASURE;
    }
    return Kind.PURE;
  }

  /**
   * A number written alone takes the meaning of what it is used with: beside a percent it is a number of percents.
   */
  private static boolean isPlain(Operand operand) {
    return operand.kind() == Kind.PURE && operand.isWritten();
  }

  private static double getValue(Operand operand, Kind beside) {
    return isPlain(operand) && beside == Kind.PERCENT ? operand.value() / 100 : operand.value();
  }

  private static Operand multiply(Operand first, Operand second) {
    Operand left = toNumber(first, Kind.PURE);
    Operand right = toNumber(second, Kind.PURE);
    Kind kind = getKindOfProduct(left, right);
    Operand tests = left.kind() == Kind.TESTS ? left : right;
    return new Operand(kind, List.of(""), left.value() * right.value(),
        tests.share() * (tests == left ? right : left).value(), tests.total(), left.isWritten() && right.isWritten());
  }

  private static Kind getKindOfProduct(Operand left, Operand right) {
    if (isFactor(left) != isFactor(right)) {
      return isFactor(left) ? right.kind() : left.kind();
    }
    if (!isFactor(left)) {
      return Kind.MEASURE;
    }
    boolean isPercent = left.kind() == right.kind() ? left.kind() == Kind.PERCENT
        : !(left.kind() == Kind.PERCENT ? left : right).isWritten();
    return isPercent ? Kind.PERCENT : Kind.PURE;
  }

  private static Operand divide(Operand first, Operand second) {
    Operand left = toNumber(first, Kind.PURE);
    Operand right = toNumber(second, Kind.PURE);
    boolean isRatio = left.kind() == right.kind() && !right.isWritten();
    Kind kind = isRatio ? Kind.PURE : isFactor(right) ? left.kind() : Kind.MEASURE;
    return new Operand(kind, List.of(""), left.value() / right.value(), left.share() / right.value(), left.total(),
        left.isWritten() && right.isWritten());
  }

  /**
   * What multiplies another value without changing its meaning.
   */
  private static boolean isFactor(Operand operand) {
    return operand.kind() == Kind.PURE || operand.kind() == Kind.PERCENT;
  }

  private static boolean compare(Operand left, String sign, Operand right) {
    if ((left.kind() == Kind.TEXT && isTextOrPlain(right)) || (right.kind() == Kind.TEXT && isTextOrPlain(left))) {
      return compareTexts(left, sign, right);
    }
    Operand first = toNumber(left, right.kind());
    Operand second = toNumber(right, left.kind());
    double one = getComparable(first, second);
    double other = getComparable(second, first);
    if (Double.isNaN(one) || Double.isNaN(other)) {
      return false;
    }
    boolean areEqual = one == other || Math.abs(one - other) < PRECISION * Math.max(1, Math.abs(one));
    return isInOrder(areEqual ? 0 : Double.compare(one, other), sign);
  }

  private static double getComparable(Operand operand, Operand other) {
    if (other.kind() != Kind.PERCENT) {
      return operand.value();
    }
    if (operand.kind() == Kind.MEASURE) {
      throw new IllegalArgumentException("a percent is compared only with a number of tests, a ratio or a percent");
    }
    return operand.kind() == Kind.TESTS ? operand.share() : getValue(operand, Kind.PERCENT);
  }

  private static boolean isTextOrPlain(Operand operand) {
    return operand.kind() == Kind.TEXT || isPlain(operand);
  }

  /**
   * One of several values of an attribute is enough to be like what is written; two launches are compared by all of them.
   */
  private static boolean compareTexts(Operand left, String sign, Operand right) {
    if (left.isWritten() && !right.isWritten()) {
      return compareTexts(right, SIGNS_FROM_THE_RIGHT.getOrDefault(sign, sign), left);
    }
    String other = right.text().toLowerCase(Locale.ROOT);
    boolean isMissing = left.text().isEmpty() || other.isEmpty();
    if (isMissing && (isPlain(left) || isPlain(right))) {
      return false;
    }
    Stream<String> texts = (right.isWritten() ? left.texts() : List.of(left.text())).stream()
        .map(text -> text.toLowerCase(Locale.ROOT));
    if (sign.startsWith("<") || sign.startsWith(">")) {
      return !isMissing && texts.anyMatch(text -> isInOrder(compareVersions(text, other), sign));
    }
    boolean isLike = texts.anyMatch(text -> right.isWritten() ? TextPattern.matches(other, text) : text.equals(other));
    return isLike != "!=".equals(sign);
  }

  private static int compareVersions(String first, String second) {
    Matcher left = PART_OF_VERSION.matcher(first);
    Matcher right = PART_OF_VERSION.matcher(second);
    boolean hasLeft = left.find();
    boolean hasRight = right.find();
    while (hasLeft && hasRight) {
      boolean areNumbers = Character.isDigit(left.group().charAt(0)) && Character.isDigit(right.group().charAt(0));
      int order = areNumbers ? new BigInteger(left.group()).compareTo(new BigInteger(right.group()))
          : left.group().compareTo(right.group());
      if (order != 0) {
        return order;
      }
      hasLeft = left.find();
      hasRight = right.find();
    }
    return Boolean.compare(hasLeft, hasRight);
  }

  private static boolean isInOrder(int order, String sign) {
    return switch (sign) {
      case "<" -> order < 0;
      case "<=" -> order <= 0;
      case ">" -> order > 0;
      case ">=" -> order >= 0;
      case "!=" -> order != 0;
      default -> order == 0;
    };
  }

  private static String quote(String text) {
    return "\"" + text + "\"";
  }
}
