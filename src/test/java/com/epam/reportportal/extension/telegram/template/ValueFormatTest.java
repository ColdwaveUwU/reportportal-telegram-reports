package com.epam.reportportal.extension.telegram.template;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
  void knowsEveryZoneOfJava() {
    Instant morning = Instant.parse("2026-12-24T09:00:00Z");
    Map.of("+03:00", "12:00", "+3", "12:00", "UTC+3", "12:00", "GMT+03:00", "12:00", "CET", "10:00", "US/Eastern", "04:00",
            "Japan", "18:00", "UTC", "09:00", "-0330", "05:30")
        .forEach((zone, time) -> assertEquals(time, ValueFormat.DEFAULT.write(morning, "HH:mm " + zone), zone));
    assertEquals("2026-12-24T12:00:00+03:00", ValueFormat.DEFAULT.write(morning, "Europe/Moscow"));
    assertEquals("09:00 +0000", ValueFormat.DEFAULT.write(morning, "HH:mm Z"));
  }

  @Test
  void refusesUnknownZoneInsteadOfTimeOfUtc() {
    for (String format : List.of("HH:mm MSK", "HH:mm msk", "HH:mm (MSK)", "HH:mm MSK dd.MM", "HH:mm +3:00", "HH:mm +25",
        "HH:mm UTC+25", "HH:mm UTC +3", "HH:mm Asya/Baku", "HH:mm EST", "+03:00 HH:mm")) {
      assertThrows(RuntimeException.class, () -> ValueFormat.DEFAULT.write(TIME, format), format);
    }
  }

  @Test
  void looksForZoneQuickly() {
    assertTrue(assertTimeoutPreemptively(Duration.ofSeconds(5), () -> ValueFormat.DEFAULT.write(TIME, "Aa_".repeat(40_000)))
        .endsWith("PM_"));
  }

  @Test
  void takesPatternForNoZone() {
    Map.of("Ed/M", "Thu24/12", "yyyyMMdd", "20261224", "d MMM", "24 Dec", "EEE d", "Thu 24", "HH:mm 'MSK'",
            "22:50 MSK", "HH:mm МСК", "22:50 МСК", "dMy", "24122026", "HH:mm:ss.SSS", "22:50:57.000", "D", "358")
        .forEach((format, time) -> assertEquals(time, ValueFormat.DEFAULT.write(TIME, format), format));
    assertEquals("24/12/2026", ValueFormat.DEFAULT.write(TIME, "dd/MM/yyyy"));
    assertEquals("Thu24/12", ValueFormat.DEFAULT.write(TIME, "Edd/MM"));
  }

  @Test
  void writesTimeByPatternAndZone() {
    assertEquals("2026-12-24T22:50:57Z", ValueFormat.DEFAULT.write(TIME, ""));
    assertEquals("24.12.2026 22:50", ValueFormat.DEFAULT.write(TIME, "dd.MM.yyyy HH:mm"));
    assertEquals("25 Dec, 01:50", ValueFormat.DEFAULT.write(TIME, "d MMM, HH:mm Europe/Moscow"));
    assertEquals("24/12 19:50", ValueFormat.DEFAULT.write(TIME, "dd/MM HH:mm GMT-3"));
  }

  @Test
  void writesDuration() {
    assertEquals("1h 27m", ValueFormat.DEFAULT.write(DURATION, ""));
    assertEquals("2m 5s", ValueFormat.DEFAULT.write(Duration.ofSeconds(125), ""));
    assertEquals("1:27:06", ValueFormat.DEFAULT.write(DURATION, "H:mm:ss"));
    assertEquals("1 ч 27 мин", ValueFormat.DEFAULT.write(DURATION, "H ч m мин"));
    assertEquals("87", ValueFormat.DEFAULT.write(DURATION, "m"));
  }

  @Test
  void limitsListTextAndDigits() {
    List<String> tests = IntStream.rangeClosed(1, 12).mapToObj(number -> "• " + number).toList();
    assertEquals("• 1\n• 2\n… +10", ValueFormat.DEFAULT.write(tests, "2"));
    assertEquals(11, ValueFormat.DEFAULT.write(tests, "").lines().count());
    assertEquals(12, ValueFormat.DEFAULT.write(tests, "20").lines().count());
    assertEquals("a &lt; …", ValueFormat.DEFAULT.write("a < b and c", "5"));
    assertEquals(1970, ValueFormat.DEFAULT.write("x".repeat(5000), "").length());
    assertEquals("97%", ValueFormat.DEFAULT.write(new Percent(9779, 10_000), "0"));
    assertEquals("97.7%", ValueFormat.DEFAULT.write(new Percent(9779, 10_000), ""));
    assertEquals("99.99%", ValueFormat.DEFAULT.write(new Percent(99_999, 100_000), "2"));
    assertEquals("29.0%", ValueFormat.DEFAULT.write(new Percent(29, 100), ""));
  }

  @Test
  void cutsTextBetweenWholeCharacters() {
    assertEquals("run 🔥…", ValueFormat.DEFAULT.write("run 🔥🔥🔥", "6"));
    assertEquals("run 🔥🔥🔥", ValueFormat.DEFAULT.write("run 🔥🔥🔥", "7"));
  }

  @Test
  void putsTextInPlaceOfValue() {
    String icons = "PASSED=🟢|FAILED=<b>🔴</b>|*=?";
    Map.of("PASSED", "🟢", "failed", "<b>🔴</b>", "STOPPED", "?")
        .forEach((status, icon) -> assertEquals(icon, ValueFormat.DEFAULT.write(status, icons)));
    assertEquals("STOPPED", ValueFormat.DEFAULT.write("STOPPED", "PASSED=🟢"));
    assertEquals("none", ValueFormat.DEFAULT.write(0, "0=none"));
    assertEquals("5", ValueFormat.DEFAULT.write(5, "0=none"));
    assertEquals("no branch", ValueFormat.DEFAULT.write("", "=no branch"));
    assertEquals("other", ValueFormat.DEFAULT.write("release/10.0", "main=main|release/*=other|*=?"));
  }

  @Test
  void looksForTextByValueItself() {
    for (String name : List.of("100%", "100", "100.0%")) {
      assertEquals("all", ValueFormat.DEFAULT.write(new Percent(5, 5), name + "=all|*=not all"));
    }
    assertEquals("not all", ValueFormat.DEFAULT.write(new Percent(4999, 5000), "100%=all|*=not all"));
    assertEquals("research", ValueFormat.DEFAULT.write("R&D", "R&D=research|*=?"));
    assertEquals("research", ValueFormat.DEFAULT.write("R&D", "R&amp;D=research|*=?"));
  }

  @Test
  void writesNothingForMissingValueAndRefusesWrongFormat() {
    assertEquals("", ValueFormat.DEFAULT.write("", "dd.MM"));
    assertThrows(RuntimeException.class, () -> ValueFormat.DEFAULT.write(TIME, "qwerty"));
    assertThrows(RuntimeException.class, () -> ValueFormat.DEFAULT.write(TIME, "HH:mm Europe/Nowhere"));
    assertThrows(RuntimeException.class, () -> ValueFormat.DEFAULT.write("text", "dd.MM"));
    assertThrows(RuntimeException.class, () -> ValueFormat.DEFAULT.write(5, "10"));
    assertThrows(RuntimeException.class, () -> ValueFormat.DEFAULT.write(List.of(), "all"));
    assertThrows(RuntimeException.class, () -> ValueFormat.DEFAULT.write(new Percent(1, 3), "2000000000"));
    assertThrows(RuntimeException.class, () -> ValueFormat.DEFAULT.write("text", "0"));
  }
}
