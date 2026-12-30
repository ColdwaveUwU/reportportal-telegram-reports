package com.epam.reportportal.extension.telegram.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class LogTextTest {

  @Test
  void keepsTextInOneLine() {
    for (String end : new String[]{"\n", "\r", "\u0085", "\u2028", "\u2029", "\u001b", "\u0000", "\u202E", "\u2066"}) {
      assertEquals("a ERROR b", LogText.toLine("a" + end + "ERROR b"), () -> Integer.toHexString(end.charAt(0)));
    }
    assertEquals("a  b", LogText.toLine("a\r\nb"));
  }

  @Test
  void leavesUsualText() {
    for (String text : new String[]{"", "Ночные прогоны 👩‍👩‍👧 №5", "é ü 中文 {name} \\n"}) {
      assertEquals(text, LogText.toLine(text));
    }
    assertEquals("null", LogText.toLine(null));
  }

  @Test
  void cutsLongText() {
    assertEquals("x".repeat(997) + "...", LogText.toLine("x".repeat(100_000)));
    assertEquals("x".repeat(1000), LogText.toLine("x".repeat(1000)));
  }
}
