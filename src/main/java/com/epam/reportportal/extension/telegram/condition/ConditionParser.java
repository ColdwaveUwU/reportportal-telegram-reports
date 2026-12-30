package com.epam.reportportal.extension.telegram.condition;

import com.epam.reportportal.extension.telegram.condition.Expression.All;
import com.epam.reportportal.extension.telegram.condition.Expression.Any;
import com.epam.reportportal.extension.telegram.condition.Expression.Calculation;
import com.epam.reportportal.extension.telegram.condition.Expression.Calculation.Step;
import com.epam.reportportal.extension.telegram.condition.Expression.Comparison;
import com.epam.reportportal.extension.telegram.condition.Expression.LaunchValue;
import com.epam.reportportal.extension.telegram.condition.Expression.Not;
import com.epam.reportportal.extension.telegram.condition.Expression.Written;
import com.epam.reportportal.extension.telegram.template.Keys;
import com.epam.reportportal.extension.telegram.template.MistakeException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * Parses a condition into a tree. The parser goes from the weakest operator to the strongest: {@code or}, {@code and},
 * {@code not}, comparisons, sums, products.
 */
final class ConditionParser {

  private static final Pattern OR = Pattern.compile("(?i)or\\b|\\|\\|");
  private static final Pattern AND = Pattern.compile("(?i)and\\b|&&");
  private static final Pattern NOT = Pattern.compile("(?i)not\\b|!(?!=)");
  private static final Pattern OPEN = Pattern.compile("\\(");
  private static final Pattern CLOSE = Pattern.compile("\\)");
  private static final Pattern QUOTED = Pattern.compile("'[^']*'|\"[^\"]*\"");
  /**
   * The plus of a full time, such as {@code 2026-12-24T22:50:57+03:00}, is not an operator.
   */
  private static final Pattern WORD = Pattern.compile(
      "\\d{4}-\\d\\d-\\d\\dT[\\d:.]+\\+\\d\\d:\\d\\d|[\\p{L}\\d_*][\\p{L}\\d_.:/*-]*");

  /**
   * A number, but not the start of a text such as {@code 10.0.5}, {@code 2026-12-27} or {@code 10*}. A minus or a slash
   * before a value or a bracket is an operator. So is a star before a value, a bracket or another number.
   */
  private static final Pattern NUMBER = Pattern.compile(
      "-?\\d+([.,]\\d+)?( *%|(?![\\p{L}\\d_.:]|[/-](?! *[{($])|\\*(?! *[\\d{($-])))");
  private static final int MAX_DEPTH = 100;

  private final Tokens tokens;
  private final Set<String> keys = new LinkedHashSet<>();
  private int depth;

  /**
   * The last comparison that was read, or a value without a sign. It tells what is missing after it.
   */
  private Expression last;

  private ConditionParser(Tokens tokens) {
    this.tokens = tokens;
  }

  /**
   * @throws MistakeException when the condition cannot be parsed; the message explains why
   */
  static Condition parse(String text) {
    ConditionParser parser = new ConditionParser(new Tokens(text));
    Expression expression = parser.readOr();
    if (!parser.tokens.isEnd()) {
      throw parser.describeRest();
    }
    return new Condition(expression, parser.keys);
  }

  private MistakeException describeRest() {
    String rest = tokens.getRest();
    String advice;
    if (rest.startsWith(")")) {
      advice = "this bracket closes nothing";
    } else if (last instanceof LaunchValue || last instanceof Calculation) {
      advice = "a sign is expected there: " + Sign.list();
    } else if (last instanceof Written || !(rest.startsWith("{") || rest.startsWith("("))) {
      advice = "a text with spaces goes in quotes";
    } else {
      advice = "\"and\" or \"or\" is expected there";
    }
    return new MistakeException(Texts.quote(rest) + " is not understood; " + advice);
  }

  private Expression readOr() {
    return readJoined(this::readAnd, OR, Any::new);
  }

  private Expression readAnd() {
    return readJoined(this::readNot, AND, All::new);
  }

  /**
   * Keeps the parts in a list and not in a nested tree. A condition may have thousands of parts, and a deep tree would
   * overflow the stack.
   */
  private Expression readJoined(Supplier<Expression> next, Pattern sign, Function<List<Expression>, Expression> join) {
    List<Expression> parts = new ArrayList<>();
    do {
      parts.add(next.get());
    } while (tokens.take(sign).isPresent());
    return parts.size() == 1 ? parts.getFirst() : join.apply(parts);
  }

  private Expression readNot() {
    return tokens.take(NOT).isPresent() ? new Not(readDeeper(this::readNot)) : readComparison();
  }

  private Expression readDeeper(Supplier<Expression> inside) {
    if (++depth > MAX_DEPTH) {
      throw new MistakeException("there are too many brackets");
    }
    Expression read = inside.get();
    depth--;
    return read;
  }

  private Expression readComparison() {
    Expression left = readSum();
    Optional<String> sign = tokens.take(Sign.ANY);
    last = sign.isPresent() ? new Comparison(left, Sign.read(sign.get()), readSum()) : left;
    return last;
  }

  private Expression readSum() {
    return readCalculation(this::readProduct, Operator.OF_SUM);
  }

  private Expression readProduct() {
    return readCalculation(this::readValue, Operator.OF_PRODUCT);
  }

  private Expression readCalculation(Supplier<Expression> next, Pattern operator) {
    Expression first = next.get();
    List<Step> steps = new ArrayList<>();
    for (Optional<String> sign = tokens.take(operator); sign.isPresent(); sign = tokens.take(operator)) {
      steps.add(new Step(Operator.read(sign.get()), next.get()));
    }
    return steps.isEmpty() ? first : new Calculation(first, steps);
  }

  private Expression readValue() {
    if (tokens.take(OPEN).isPresent()) {
      Expression inside = readDeeper(this::readOr);
      tokens.take(CLOSE).orElseThrow(
          () -> tokens.isEnd() ? new MistakeException("a bracket is not closed") : describeRest());
      return inside;
    }
    return tokens.take(Keys.IN_CONDITION).map(this::readKey)
        .or(() -> tokens.take(NUMBER).map(number -> new Written(Texts.ofWritten(number).toNumber())))
        .or(() -> tokens.take(QUOTED).map(text -> new Written(Texts.ofWritten(text.substring(1, text.length() - 1)))))
        .or(() -> tokens.take(WORD).map(word -> new Written(Texts.ofWritten(word))))
        .orElseThrow(() -> new MistakeException(tokens.isEnd() ? "a value is missing at the end"
            : "a value is expected at " + Texts.quote(tokens.getRest())));
  }

  private Expression readKey(String braces) {
    String key = Keys.readInCondition(braces);
    keys.add(key);
    return new LaunchValue(key);
  }
}
