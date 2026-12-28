package com.epam.reportportal.extension.telegram.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.Random;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class TextPatternTest {

  @Test
  void findsAnythingInPlaceOfStar() {
    assertTrue(TextPattern.matches("release/*", "Release/10.0"));
    assertTrue(TextPattern.matches("*", ""));
    assertTrue(TextPattern.matches("*b*", "abc"));
    assertTrue(TextPattern.matches("a.c", "A.C"));
    assertFalse(TextPattern.matches("a.c", "abc"));
    assertFalse(TextPattern.matches("ab*ba", "aba"));
    assertFalse(TextPattern.matches("release", "release/10.0"));
  }

  @Test
  void agreesWithRegularExpression() {
    Random random = new Random(1);
    for (int count = 0; count < 20_000; count++) {
      String pattern = getText(random, "ab*", 6);
      String text = getText(random, "ab", 7);
      assertEquals(Pattern.matches(pattern.replace("*", ".*"), text), TextPattern.matches(pattern, text),
          pattern + " " + text);
    }
  }

  @Test
  void takesNoLongerWithManyStars() {
    assertFalse(assertTimeoutPreemptively(Duration.ofSeconds(5),
        () -> TextPattern.matches("*a".repeat(50) + "*b", "a".repeat(5_000))));
  }

  private static String getText(Random random, String letters, int limit) {
    return random.ints(random.nextInt(limit), 0, letters.length()).mapToObj(index -> letters.substring(index, index + 1))
        .reduce("", String::concat);
  }
}
