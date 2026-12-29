package com.epam.reportportal.extension.telegram.condition;

import static com.epam.reportportal.extension.telegram.TestSpeed.runQuickly;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.fail;

import com.epam.reportportal.extension.telegram.TestLaunches;
import com.epam.reportportal.extension.telegram.launch.LaunchValues;
import com.epam.reportportal.extension.telegram.template.MistakeException;
import com.epam.ta.reportportal.entity.ItemAttribute;
import com.epam.ta.reportportal.entity.launch.Launch;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Uses a fixed seed, so the conditions are always the same.
 */
class RandomConditionTest {

  private static final List<String> PARTS = List.of("{statistics$executions$failed}", "{passingRate}", "{duration}",
      "{attributes.branch}", "{attributes.none}", "{previous.number}", "{newFailures}", "{startTime}", "{nothing}", "{", "}",
      "(", ")", "and", "or", "not", "!", "!=", "=", "==", "<", "<=", ">", ">=", "+", "-", "*", "/", "%", "10", "10%", "0",
      "1.5", "1,5", "-3", "'a b'", "\"", "'", "release/*", "10.0.5", "2026-12-24", "&&", "||", " ", "🔥", "ё", ";", "$");

  private static final List<String> SIGNS = List.of("<", "<=", ">", ">=", "=", "!=");

  private final Random random = new Random(20261228);

  /** 10 tests in 87 minutes: 7 passed, 3 failed. */
  private final LaunchValues values = createValues();

  /**
   * Any other exception would lose the message.
   */
  @Test
  void isReadOrNamesMistake() {
    for (int number = 0; number < 20_000; number++) {
      StringBuilder condition = new StringBuilder();
      for (int part = random.nextInt(9); part >= 0; part--) {
        condition.append(PARTS.get(random.nextInt(PARTS.size()))).append(random.nextBoolean() ? " " : "");
      }
      try {
        Condition.parse(condition.toString()).isMet(values);
      } catch (MistakeException e) {
        assertFalse(e.getMessage().isBlank(), condition.toString());
      } catch (RuntimeException | StackOverflowError e) {
        fail(condition.toString(), e);
      }
    }
  }

  /**
   * Calculates random formulas in Java too and compares the results.
   */
  @Test
  void keepsOrderOfSigns() {
    for (int number = 0; number < 3_000; number++) {
      StringBuilder text = new StringBuilder();
      boolean expected = createOr(text, 3);
      assertEquals(expected, Condition.parse(text.toString()).isMet(values), text.toString());
    }
  }

  @Test
  void readsLongConditionAtOnce() {
    for (String condition : List.of("1".repeat(200_000), "1.".repeat(100_000), "'".repeat(200_001), "a".repeat(200_000),
        "{".repeat(200_000), "{passingRate} < 5 or ".repeat(10_000) + "{passingRate}", " ".repeat(200_000) + "x",
        "-".repeat(200_000), "{attributes.branch} = " + "*a".repeat(100_000))) {
      runQuickly(condition.substring(0, 30), () -> {
        try {
          return Condition.parse(condition).isMet(values);
        } catch (MistakeException e) {
          return e.getMessage();
        }
      });
    }
  }

  private boolean createOr(StringBuilder text, int depth) {
    boolean isMet = createAnd(text, depth);
    for (int more = random.nextInt(3); more > 0; more--) {
      text.append(random.nextBoolean() ? " or " : " || ");
      isMet |= createAnd(text, depth);
    }
    return isMet;
  }

  private boolean createAnd(StringBuilder text, int depth) {
    boolean isMet = createNot(text, depth);
    for (int more = random.nextInt(3); more > 0; more--) {
      text.append(random.nextBoolean() ? " and " : " && ");
      isMet &= createNot(text, depth);
    }
    return isMet;
  }

  private boolean createNot(StringBuilder text, int depth) {
    if (random.nextInt(4) == 0) {
      text.append(random.nextBoolean() ? "not " : "!");
      return !createNot(text, depth);
    }
    if (depth > 0 && random.nextInt(3) == 0) {
      text.append("(");
      boolean isMet = createOr(text, depth - 1);
      text.append(")");
      return isMet;
    }
    double left = createSum(text);
    String sign = SIGNS.get(random.nextInt(SIGNS.size()));
    text.append(random.nextBoolean() ? sign : " " + sign + " ");
    double right = createSum(text);
    return isMet(left, sign, right);
  }

  private static boolean isMet(double left, String sign, double right) {
    return switch (sign) {
      case "<" -> left < right;
      case "<=" -> left <= right;
      case ">" -> left > right;
      case ">=" -> left >= right;
      case "=" -> left == right;
      default -> left != right;
    };
  }

  private double createSum(StringBuilder text) {
    text.append("{statistics$executions$failed}");
    double sum = 3;
    for (int more = random.nextInt(3); more > 0; more--) {
      boolean isPlus = random.nextBoolean();
      text.append(isPlus ? " + " : " - ");
      int first = random.nextInt(9);
      int second = random.nextInt(9);
      text.append(first).append("*").append(second);
      sum += (isPlus ? 1 : -1) * first * second;
    }
    return sum;
  }

  private static LaunchValues createValues() {
    Launch launch = TestLaunches.launch(8);
    launch.setAttributes(Set.of(new ItemAttribute("branch", "main", false)));
    launch.setStatistics(TestLaunches.statistics(Map.of("executions$total", 10, "executions$passed", 7,
        "executions$failed", 3)));
    return TestLaunches.values(launch);
  }
}
