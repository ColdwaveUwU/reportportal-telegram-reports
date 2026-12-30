package com.epam.reportportal.extension.telegram.condition;

import static com.epam.reportportal.extension.telegram.TestSpeed.runQuickly;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import java.util.List;
import java.util.Random;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Uses a fixed seed, so the versions are always the same.
 */
class VersionsTest {

  private static final Pattern PART = Pattern.compile("\\d+|\\D+");
  /** The last two are digits of other alphabets, which are letters here. */
  private static final List<String> PIECES = List.of("0", "00", "1", "2", "9", "10", "010", "123456789012345678901", ".",
      "-", "a", "B", "rc", " ", "🔥", "\u0663", "\uFF15");

  private final Random random = new Random(20261230);

  @Test
  void comparesDigitsAsNumbers() {
    for (int number = 0; number < 50_000; number++) {
      String first = create();
      String second = random.nextInt(5) == 0 ? first.replace("1", "01") : create();
      assertEquals(compareNumbers(first, second), Integer.signum(Versions.compare(first, second)), first + " and " + second);
    }
  }

  @Test
  void comparesLongNumbersAtOnce() {
    String long9 = "9".repeat(1_000_000);
    assertTrue(runQuickly("a million digits", () -> Versions.compare("0".repeat(1_000_000) + "1", long9)) < 0);
    assertEquals(0, runQuickly("equal numbers", () -> Versions.compare("0" + long9, long9)));
  }

  private String create() {
    StringBuilder text = new StringBuilder();
    for (int piece = random.nextInt(6); piece > 0; piece--) {
      text.append(PIECES.get(random.nextInt(PIECES.size())));
    }
    return text.toString();
  }

  /**
   * The plain way: slow for long numbers, but surely right.
   */
  private static int compareNumbers(String first, String second) {
    List<String> left = PART.matcher(first).results().map(MatchResult::group).toList();
    List<String> right = PART.matcher(second).results().map(MatchResult::group).toList();
    for (int index = 0; index < Math.min(left.size(), right.size()); index++) {
      boolean areNumbers = left.get(index).matches("\\d+") && right.get(index).matches("\\d+");
      int order = areNumbers ? new BigInteger(left.get(index)).compareTo(new BigInteger(right.get(index)))
          : left.get(index).compareTo(right.get(index));
      if (order != 0) {
        return Integer.signum(order);
      }
    }
    return Integer.compare(left.size(), right.size());
  }
}
