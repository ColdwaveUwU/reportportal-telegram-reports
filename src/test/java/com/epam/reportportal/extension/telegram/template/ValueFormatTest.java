package com.epam.reportportal.extension.telegram.template;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class ValueFormatTest {

  private static final Instant TIME = Instant.parse("2026-12-24T22:50:57Z");
  private static final Duration DURATION = Duration.ofSeconds(5226);

  @Test
  void writesTimeByPatternAndZone() {
    assertEquals("2026-12-24T22:50:57Z", ValueFormat.write(TIME, ""));
    assertEquals("24.12.2026 22:50", ValueFormat.write(TIME, "dd.MM.yyyy HH:mm"));
    assertEquals("25 Dec, 01:50", ValueFormat.write(TIME, "d MMM, HH:mm Europe/Moscow"));
    assertEquals("24/12 19:50", ValueFormat.write(TIME, "dd/MM HH:mm GMT-3"));
  }

  @Test
  void writesDuration() {
    assertEquals("1h 27m", ValueFormat.write(DURATION, ""));
    assertEquals("2m 5s", ValueFormat.write(Duration.ofSeconds(125), ""));
    assertEquals("1:27:06", ValueFormat.write(DURATION, "H:mm:ss"));
    assertEquals("1 ч 27 мин", ValueFormat.write(DURATION, "H ч m мин"));
    assertEquals("87", ValueFormat.write(DURATION, "m"));
  }

  @Test
  void limitsListTextAndDigits() {
    List<String> tests = IntStream.rangeClosed(1, 12).mapToObj(number -> "• " + number).toList();
    assertEquals("• 1\n• 2\n… +10", ValueFormat.write(tests, "2"));
    assertEquals(11, ValueFormat.write(tests, "").lines().count());
    assertEquals(12, ValueFormat.write(tests, "20").lines().count());
    assertEquals("a &lt; …", ValueFormat.write("a < b and c", "5"));
    assertEquals(1970, ValueFormat.write("x".repeat(5000), "").length());
    assertEquals("97%", ValueFormat.write(new Percent(9779, 10_000), "0"));
    assertEquals("97.7%", ValueFormat.write(new Percent(9779, 10_000), ""));
    assertEquals("99.99%", ValueFormat.write(new Percent(99_999, 100_000), "2"));
    assertEquals("29.0%", ValueFormat.write(new Percent(29, 100), ""));
  }

  @Test
  void cutsTextBetweenWholeCharacters() {
    assertEquals("run 🔥…", ValueFormat.write("run 🔥🔥🔥", "6"));
    assertEquals("run 🔥🔥🔥", ValueFormat.write("run 🔥🔥🔥", "7"));
  }

  @Test
  void putsTextInPlaceOfValue() {
    String icons = "PASSED=🟢|FAILED=<b>🔴</b>|*=?";
    Map.of("PASSED", "🟢", "failed", "<b>🔴</b>", "STOPPED", "?")
        .forEach((status, icon) -> assertEquals(icon, ValueFormat.write(status, icons)));
    assertEquals("STOPPED", ValueFormat.write("STOPPED", "PASSED=🟢"));
    assertEquals("none", ValueFormat.write(0, "0=none"));
    assertEquals("5", ValueFormat.write(5, "0=none"));
    assertEquals("no branch", ValueFormat.write("", "=no branch"));
    assertEquals("other", ValueFormat.write("release/10.0", "main=main|release/*=other|*=?"));
  }

  @Test
  void looksForTextByValueItself() {
    for (String name : List.of("100%", "100", "100.0%")) {
      assertEquals("all", ValueFormat.write(new Percent(5, 5), name + "=all|*=not all"));
    }
    assertEquals("not all", ValueFormat.write(new Percent(4999, 5000), "100%=all|*=not all"));
    assertEquals("research", ValueFormat.write("R&D", "R&D=research|*=?"));
    assertEquals("research", ValueFormat.write("R&D", "R&amp;D=research|*=?"));
  }

  @Test
  void writesNothingForMissingValueAndRefusesWrongFormat() {
    assertEquals("", ValueFormat.write("", "dd.MM"));
    assertThrows(RuntimeException.class, () -> ValueFormat.write(TIME, "qwerty"));
    assertThrows(RuntimeException.class, () -> ValueFormat.write(TIME, "HH:mm Europe/Nowhere"));
    assertThrows(RuntimeException.class, () -> ValueFormat.write("text", "dd.MM"));
    assertThrows(RuntimeException.class, () -> ValueFormat.write(5, "10"));
    assertThrows(RuntimeException.class, () -> ValueFormat.write(List.of(), "all"));
    assertThrows(RuntimeException.class, () -> ValueFormat.write(new Percent(1, 3), "2000000000"));
    assertThrows(RuntimeException.class, () -> ValueFormat.write("text", "0"));
  }
}
