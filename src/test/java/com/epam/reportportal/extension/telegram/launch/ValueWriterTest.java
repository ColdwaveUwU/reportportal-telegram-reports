package com.epam.reportportal.extension.telegram.launch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.TestLaunches;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison.FailedTest;
import com.epam.reportportal.extension.telegram.template.MessageStyle;
import com.epam.reportportal.extension.telegram.template.MistakeException;
import com.epam.ta.reportportal.entity.launch.Launch;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ValueWriterTest {

  private static final LaunchComparison CHANGES = new LaunchComparison(new Launch(5L),
      List.of(new FailedTest("a<1>.js", "1.2")), 0);

  private final Launch launch = TestLaunches.launchWithValues();

  @Test
  void writesEstimateAsDuration() {
    assertEquals("", write("approximateDuration", "", writer("", MessageStyle.DEFAULT)));
    launch.setApproximateDuration(312.4567);
    ValueWriter estimated = writer("", MessageStyle.DEFAULT);
    assertEquals("5m 12s", write("approximateDuration", "", estimated));
    assertEquals("0:05", write("approximateDuration", "H:mm", estimated));
    assertEquals(List.of(), estimated.getProblems());
    launch.setApproximateDuration(59.9996);
    assertEquals("1m 0s", write("approximateDuration", "", writer("", MessageStyle.DEFAULT)));
  }

  @Test
  void writesLineOfFailedTestAsRuleWants() {
    MessageStyle style = MessageStyle.of("", "", "❌ <b>{name|4}</b> <a href='{link}'>open</a>");
    assertEquals("❌ <b>a&lt;1…</b> <a href='https://rp.example/8/1/2/log'>open</a>",
        write("newFailures.list", "", writer("https://rp.example/8", style)));
    assertEquals("❌ <b>a&lt;1…</b> open", write("newFailures.list", "", writer("", style)));
    assertEquals("• a&lt;1&gt;.js", write("newFailures.list", "", writer("", MessageStyle.DEFAULT)));
  }

  /**
   * A message has no room for more tests than characters.
   */
  @Test
  void listsNoMoreTestsThanMessageHasLetters() {
    LaunchComparison many = new LaunchComparison(new Launch(5L), Collections.nCopies(5000, new FailedTest("a", "1.2")), 0);
    ValueWriter writer = new ValueWriter(new LaunchValues(new ReportedLaunch("docs", launch, ""), () -> Optional.of(many),
        id -> Optional.empty(), MessageStyle.DEFAULT));
    assertTrue(write("newFailures.list", "5000", writer).endsWith("\n… +904"));
  }

  /**
   * The fitter writes a long list many times while it shortens the message.
   */
  @Test
  void writesLineOfTestOnce() {
    FailureLines lines = lines(Duration.ofMinutes(1));
    assertSame(lines.get(0), lines.get(0));
  }

  /**
   * All the lines are written for one place of a template, so nothing else would stop them.
   */
  @Test
  void stopsLinesThatTakeTooMuchTime() {
    FailureLines lines = lines(Duration.ofNanos(-1));
    assertThrows(MistakeException.class, () -> lines.get(0));
  }

  private FailureLines lines(Duration limit) {
    return new FailureLines(CHANGES.newFailed(), new ReportedLaunch("docs", launch, ""), MessageStyle.DEFAULT,
        new WorkLimit(limit));
  }

  @Test
  void writesTimeInZoneAndLanguageOfRule() {
    ValueWriter russian = writer("", MessageStyle.of("Europe/Moscow", "ru", ""));
    assertEquals("24 декабря 22:50", write("startTime", "d MMMM HH:mm", russian));
    assertEquals("24 декабря 19:50", write("startTime", "d MMMM HH:mm UTC", russian));
    assertEquals("2026-12-24T22:50:57+03:00", write("startTime", "", russian));
  }

  @Test
  void writesTimeOfMoscowWhenRuleHasNoZoneOrWrongOne() {
    for (MessageStyle style : List.of(MessageStyle.DEFAULT, MessageStyle.of("nowhere", "", ""))) {
      assertEquals("2026-12-24T22:50:57+03:00", write("startTime", "", writer("", style)));
      assertEquals("24.12 22:50", write("startTime", "dd.MM HH:mm", writer("", style)));
    }
    assertEquals("2026-12-24T19:50:57Z", write("startTime", "", writer("", MessageStyle.of("UTC", "", ""))));
  }

  @Test
  void namesFormatThatDoesNotSuit() {
    ValueWriter writer = writer("", MessageStyle.DEFAULT);
    assertEquals("24.12", write("startTime", "dd.MM", writer));
    assertEquals("346", write("statistics$executions$failed", "dd.MM", writer));
    assertEquals(List.of("\"dd.MM\" is no format for \"statistics$executions$failed\""), writer.getProblems());
  }

  /**
   * The fitter writes the values with other limits. A wrong format found only then must be reported too.
   */
  @Test
  void hasProblemsOfItsCopiesWithLimits() {
    ValueWriter writer = writer("", MessageStyle.DEFAULT);
    assertEquals("Des…", write("name", "", writer.withLimits(1, 4)));
    assertEquals("true", write("rerun", "4", writer.withLimits(1, 4)));
    assertEquals(List.of("\"4\" is no format for \"rerun\""), writer.getProblems());
  }

  @Test
  void listsValuesAsPlainText() {
    Map<String, String> listed = writer("", MessageStyle.DEFAULT).toPlainText();

    assertEquals("Desktop <1>", listed.get("name"));
    assertEquals("• a<1>.js", listed.get("newFailures.list"));
    assertTrue(listed.keySet().containsAll(List.of("statistics$executions$total",
        "statistics$defects$product_bug$pb_known", "attributes.browser", "fixed", "previous.number")), listed.toString());
    assertFalse(listed.containsKey("previous.fixed"));
  }

  private static String write(String key, String format, ValueWriter writer) {
    return writer.write(key, format).orElseThrow();
  }

  private ValueWriter writer(String link, MessageStyle style) {
    return new ValueWriter(new LaunchValues(new ReportedLaunch("docs", launch, link), () -> Optional.of(CHANGES),
        id -> Optional.empty(), style));
  }
}
