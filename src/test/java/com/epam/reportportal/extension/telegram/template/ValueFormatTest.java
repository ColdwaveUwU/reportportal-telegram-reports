package com.epam.reportportal.extension.telegram.template;

import static com.epam.reportportal.extension.telegram.TestSpeed.runQuickly;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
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
  void refusesFormatThatWouldGiveWrongDuration() {
    Duration duration = Duration.ofSeconds(9960);
    Map.of("H:mm", "2:46", "HH:mm:ss", "02:46:00", "H ч m мин", "2 ч 46 мин", "H 'hours'", "2 hours", "m", "166",
        "H h", "2 h").forEach((format, written) -> assertEquals(written, write(duration, format), format));
    Map.of("HH'h'mm", "02h46", "H'h 'm'm 's's'", "2h 46m 0s", "HHhmm", "02h46", "Hh mm", "2h 46", "Hh:mm", "2h:46",
        "H:mm:ss.SSS", "2:46:00.000", "m' of 'H", "46 of 2")
        .forEach((format, written) -> assertEquals(written, write(duration, format), format));
    for (String wrong : List.of("H:MM", "h:mm", "HH:MM:SS", "m min", "H hours", "H M", "S", "yy")) {
      assertThrows(IllegalArgumentException.class, () -> write(duration, wrong), wrong);
    }
  }

  @Test
  void knowsEveryZoneOfJava() {
    Instant morning = Instant.parse("2026-12-24T09:00:00Z");
    Map.of("+03:00", "12:00", "+3", "12:00", "UTC+3", "12:00", "GMT+03:00", "12:00", "CET", "10:00", "US/Eastern", "04:00",
            "Japan", "18:00", "UTC", "09:00", "-0330", "05:30")
        .forEach((zone, time) -> assertEquals(time, write(morning, "HH:mm " + zone), zone));
    assertEquals("2026-12-24T12:00:00+03:00", write(morning, "Europe/Moscow"));
    assertEquals("09:00 +0000", write(morning, "HH:mm Z"));
  }

  @Test
  void refusesUnknownZoneInsteadOfTimeOfUtc() {
    for (String format : List.of("HH:mm MSK", "HH:mm msk", "HH:mm (MSK)", "HH:mm MSK dd.MM", "HH:mm +3:00", "HH:mm +25",
        "HH:mm UTC+25", "HH:mm UTC +3", "HH:mm Asya/Baku", "HH:mm EST", "+03:00 HH:mm")) {
      assertThrows(RuntimeException.class, () -> write(TIME, format), format);
    }
  }

  @Test
  void looksForZoneQuickly() {
    assertTrue(runQuickly("a long pattern", () -> write(TIME, "Aa_".repeat(40_000))).endsWith("PM_"));
  }

  @Test
  void takesPatternForNoZone() {
    Map.of("Ed/M", "Thu24/12", "yyyyMMdd", "20261224", "d MMM", "24 Dec", "EEE d", "Thu 24", "HH:mm 'MSK'",
            "22:50 MSK", "HH:mm МСК", "22:50 МСК", "dMy", "24122026", "HH:mm:ss.SSS", "22:50:57.000", "D", "358")
        .forEach((format, time) -> assertEquals(time, write(TIME, format), format));
    assertEquals("24/12/2026", write(TIME, "dd/MM/yyyy"));
    assertEquals("Thu24/12", write(TIME, "Edd/MM"));
  }

  @Test
  void writesTimeByPatternAndZone() {
    assertEquals("2026-12-24T22:50:57Z", write(TIME, ""));
    assertEquals("24.12.2026 22:50", write(TIME, "dd.MM.yyyy HH:mm"));
    assertEquals("25 Dec, 01:50", write(TIME, "d MMM, HH:mm Europe/Moscow"));
    assertEquals("24/12 19:50", write(TIME, "dd/MM HH:mm GMT-3"));
  }

  @Test
  void writesDuration() {
    assertEquals("1h 27m", write(DURATION, ""));
    assertEquals("2m 5s", write(Duration.ofSeconds(125), ""));
    assertEquals("1:27:06", write(DURATION, "H:mm:ss"));
    assertEquals("1 ч 27 мин", write(DURATION, "H ч m мин"));
    assertEquals("87", write(DURATION, "m"));
  }

  @Test
  void limitsListTextAndDigits() {
    List<String> tests = IntStream.rangeClosed(1, 12).mapToObj(number -> "• " + number).toList();
    assertEquals("• 1\n• 2\n… +10", write(tests, "2"));
    assertEquals(11, write(tests, "").lines().count());
    assertEquals(12, write(tests, "20").lines().count());
    assertEquals("a &lt; …", write("a < b and c", "5"));
    assertEquals(1970, write("x".repeat(5000), "").length());
    assertEquals("97%", write(new Percent(9779, 10_000), "0"));
    assertEquals("97.7%", write(new Percent(9779, 10_000), ""));
    assertEquals("99.99%", write(new Percent(99_999, 100_000), "2"));
    assertEquals("29.0%", write(new Percent(29, 100), ""));
  }

  @Test
  void cutsTextBetweenWholeCharacters() {
    assertEquals("run 🔥…", write("run 🔥🔥🔥", "6"));
    assertEquals("run 🔥🔥🔥", write("run 🔥🔥🔥", "7"));
  }

  @Test
  void putsTextInPlaceOfValue() {
    String icons = "PASSED=🟢|FAILED=<b>🔴</b>|*=?";
    Map.of("PASSED", "🟢", "failed", "<b>🔴</b>", "STOPPED", "?")
        .forEach((status, icon) -> assertEquals(icon, write(status, icons)));
    assertEquals("STOPPED", write("STOPPED", "PASSED=🟢"));
    assertEquals("none", write(0, "0=none"));
    assertEquals("5", write(5, "0=none"));
    assertEquals("no branch", write("", "=no branch"));
    assertEquals("other", write("release/10.0", "main=main|release/*=other|*=?"));
  }

  @Test
  void looksForTextByValueItself() {
    for (String name : List.of("100%", "100", "100.0%")) {
      assertEquals("all", write(new Percent(5, 5), name + "=all|*=not all"));
    }
    assertEquals("not all", write(new Percent(4999, 5000), "100%=all|*=not all"));
    assertEquals("exactly", write(new Percent(4999, 5000), "99.9=about|99.98=exactly"));
    assertEquals("other", write("main", "main|*=other"));
    assertEquals("research", write("R&D", "R&D=research|*=?"));
    assertEquals("x".repeat(1969) + "…", write("x".repeat(5000), "y=research"));
    assertEquals("research", write("R&D", "R&amp;D=research|*=?"));
  }

  @Test
  void writesNothingForMissingValueAndRefusesWrongFormat() {
    assertEquals("", write("", "dd.MM"));
    assertThrows(RuntimeException.class, () -> write(TIME, "qwerty"));
    assertThrows(RuntimeException.class, () -> write(TIME, "HH:mm Europe/Nowhere"));
    assertThrows(RuntimeException.class, () -> write("text", "dd.MM"));
    assertThrows(RuntimeException.class, () -> write(5, "10"));
    assertThrows(RuntimeException.class, () -> write(List.of(), "all"));
    assertThrows(RuntimeException.class, () -> write(new Percent(1, 3), "2000000000"));
    assertThrows(RuntimeException.class, () -> write(new Percent(1, 3), "11"));
    assertThrows(RuntimeException.class, () -> write("text", "0"));
  }

  private static String write(Object value, String format) {
    return ValueFormat.DEFAULT.write(switch (value) {
      case Instant moment -> new Time(moment);
      case Duration duration -> new Elapsed(duration);
      case Integer count -> new TestCount(count, count);
      case List<?> lines -> new TestList(lines.stream().map(String::valueOf).toList(), lines.size());
      case Value same -> same;
      default -> new Text(value.toString());
    }, format);
  }

  /**
   * One character more than a message takes, so the message is still shortened and the note names the value.
   */
  @Test
  void writesNoMoreThanMessageTakes() {
    assertEquals("a".repeat(4096) + "…", ValueFormat.DEFAULT.write(new Text("a".repeat(100_000)), "99999999"));
    assertEquals("a".repeat(4097), ValueFormat.DEFAULT.write(new Text("a".repeat(4097)), "99999999"));
  }
}
