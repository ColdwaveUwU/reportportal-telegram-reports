package com.epam.reportportal.extension.telegram.message;

import static com.epam.reportportal.extension.telegram.TestSpeed.runQuickly;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.TestMessages;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison.FailedTest;
import com.epam.reportportal.extension.telegram.launch.ReportedLaunch;
import com.epam.reportportal.extension.telegram.rule.RuleDetails;
import com.epam.reportportal.extension.telegram.template.HtmlProblems;
import com.epam.reportportal.extension.telegram.template.TelegramHtml;
import com.epam.ta.reportportal.entity.ItemAttribute;
import com.epam.ta.reportportal.entity.launch.Launch;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;
import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.Test;

class MessageFitterTest {

  private static final String LINK = "https://reportportal.example/ui/#demo/launches/all/8";

  private String description = "";
  private String address = "";
  private int comparisons;

  @Test
  void leavesShortMessageAlone() {
    LaunchMessage message = fill("{name}\n{newFailures.list|50}", 50, 10, LINK);
    assertEquals(51, message.text().lines().count());
    assertEquals(List.of(), message.notes().getAll());
  }

  @Test
  void listsFewerTestsFirst() {
    description = "d".repeat(1000);
    LaunchMessage message = fill("{name}\n{description}\n<b>{newFailures.list|50}</b>\nend", 50, 100, LINK);

    assertFits(message);
    assertEquals(List.of("The message is too long for Telegram: newFailures.list is cut to 29 tests"),
        message.notes().getAll());
    assertEquals(29, message.text().lines().filter(line -> line.contains("•")).count());
    assertTrue(message.text().endsWith("\n… +21</b>\nend"));
    assertTrue(message.text().contains(description));
    assertTrue(TelegramHtml.toPlainText(message.text()).length() > 4096 - 103);
  }

  @Test
  void keepsWithinSizeOfTextWithLinks() {
    LaunchMessage message = fill("{newFailures.list|200}", 200, 10, LINK + "?" + "x".repeat(400));

    assertFits(message);
    assertTrue(message.text().length() > 32_768 - 600);
    assertTrue(message.notes().getAll().getFirst().contains("newFailures.list is cut to "),
        message.notes().getAll().toString());
  }

  @Test
  void cutsLongValuesAfterList() {
    description = "<&> ".repeat(1000);
    address = "https://example.org/" + "p".repeat(300);
    LaunchMessage message = fill("<a href=\"{attributes.address}\">{name}</a> <i>{description|4000}</i>\n"
        + "{newFailures.list}\n{attributes.notes}", 5, 900, LINK);

    assertFits(message);
    assertTrue(message.text().contains("href=\"" + address + "\""));
    assertEquals("The message is too long for Telegram: newFailures.list is cut to 1 test", message.notes().getAll().get(0));
    assertTrue(message.notes().getAll().get(1).matches(
        "The message is too long for Telegram: description is cut to \\d{4} characters"),
        message.notes().getAll().toString());
    assertTrue(TelegramHtml.toPlainText(message.text()).length() > 4090);
  }

  @Test
  void saysNothingOfListThatIsNotCut() {
    description = "d".repeat(5000);
    assertEquals(List.of("The message is too long for Telegram: description is cut to 4086 characters"),
        fill("{description|5000}\n{newFailures.list|1}", 5, 2, "").notes().getAll());
  }

  @Test
  void neverCutsWhatStandsInTag() {
    description = "d".repeat(1000);
    address = "https://example.org/" + "p".repeat(300);
    LaunchMessage message = fill("<a href=\"{attributes.address}\">{name}</a>" + " {description}".repeat(20), 0, 0, LINK);

    assertFits(message);
    assertTrue(message.text().contains("href=\"" + address + "\""));
    assertEquals(List.of("The message is too long for Telegram: description is cut to 203 characters"),
        message.notes().getAll());
  }

  @Test
  void namesCutTextsInOrder() {
    description = "d".repeat(3000);
    address = "a".repeat(3000);
    LaunchMessage message = fill("{description|4000} {attributes.address|4000}", 0, 0, LINK);
    assertFits(message);
    assertEquals(List.of("The message is too long for Telegram: attributes.address, description are cut to 2047 characters"),
        message.notes().getAll());
  }

  /**
   * A text of a few letters is useless, so the end of the message is cut instead.
   */
  @Test
  void leavesHundredCharactersOfText() {
    description = "d".repeat(3000);
    LaunchMessage message = fill("{description|4000}" + "x".repeat(4090), 0, 0, LINK);
    assertEquals(List.of("The message is too long for Telegram: description is cut to 100 characters",
        "The template is too long for Telegram: the end of the message is cut"), message.notes().getAll());
    assertTrue(message.text().startsWith("d".repeat(99) + "…x"));
  }

  @Test
  void cutsEndOfTemplateThatIsTooLongItself() {
    LaunchMessage message = fill("<b>" + "&lt;<i>🔥</i>".repeat(1400) + "</b> end", 0, 0, LINK);

    assertEquals(List.of("longer than 4096 characters"), message.problems());
    assertEquals(List.of("The template is too long for Telegram: the end of the message is cut"), message.notes().getAll());
    assertEquals(List.of(), HtmlProblems.find(message.text()));
    assertTrue(message.text().endsWith("…</b>"));
  }

  @Test
  void choosesTextByWholeValue() {
    description = "d".repeat(1700) + " BLOCKER " + "d".repeat(1200);
    LaunchMessage message = fill("{description|*BLOCKER*=red|*=green}" + "\n{description|3000}".repeat(3), 0, 0, LINK);
    assertFits(message);
    assertEquals("red", message.text().lines().findFirst().orElseThrow());

    message = fill("{newFailures.list|*• 8*=eighth|*=other}\n{newFailures.list}", 9, 1000, LINK);
    assertFits(message);
    assertEquals("eighth", message.text().lines().findFirst().orElseThrow());

    description = "d".repeat(3000);
    message = fill("{description|y=z}".repeat(3), 0, 0, LINK);
    assertFits(message);
    assertEquals(List.of("The message is too long for Telegram: description is cut to 1365 characters"),
        message.notes().getAll());
  }

  @Test
  void writesThousandsOfFailuresAtOnce() {
    assertFits(runQuickly("a list of thousands",
        () -> fill("{newFailures}\n{newFailures.list|50000}", 50_000, 700, LINK)));
  }

  /**
   * The whole list is not even written, but it is shortened as any other.
   */
  @Test
  void shortensListThatIsLongerThanServerWrites() {
    LaunchMessage message = fill("<b>{name}</b>\n{newFailures.list|5000}\nend", 4000, 200, LINK);
    assertFits(message);
    assertTrue(message.text().startsWith("<b>Desktop</b>\n• <a href") && message.text().endsWith("\n… +3980\nend"),
        message.text());
    assertEquals(List.of("The message is too long for Telegram: newFailures.list is cut to 20 tests"),
        message.notes().getAll());
  }

  @Test
  void doesNotCompareForMessageWithoutList() {
    description = "d".repeat(5000);
    assertFits(fill("{description|5000}", 5, 10, LINK));
    assertEquals(0, comparisons);
  }

  @Test
  void namesSizeOverLimit() {
    String text = "<a href=\"https://example.org/" + "x".repeat(33_000) + "\">x</a>";
    assertEquals(List.of("longer than 32768 bytes with the tags and the links"), HtmlProblems.find(text));
    assertTrue(TelegramHtml.isShortEnough(EndCutter.cut(text, "")));
    assertFalse(TelegramHtml.isShortEnough(text));
  }

  private static void assertFits(LaunchMessage message) {
    assertEquals(List.of(), message.problems());
    assertTrue(TelegramHtml.toPlainText(message.text()).length() <= 4096);
    assertTrue(message.text().getBytes(StandardCharsets.UTF_8).length <= 32_768);
  }

  /**
   * @param length the length of every test name
   */
  private LaunchMessage fill(String template, int tests, int length, String link) {
    Launch launch = new Launch(8L);
    launch.setName("Desktop");
    launch.setDescription(description);
    launch.setAttributes(Set.of(new ItemAttribute("address", address, false), new ItemAttribute("notes", "ok", false)));
    List<FailedTest> failed = IntStream.range(0, tests)
        .mapToObj(id -> new FailedTest(StringUtils.rightPad(String.valueOf(id), length, 't'), "1." + id)).toList();
    return TestMessages.builder((id, attributes) -> {
      comparisons++;
      return Optional.of(new LaunchComparison(new Launch(5L), failed, 0));
    }).build(new ReportedLaunch("demo", launch, link), RuleDetails.read(Map.of("messageTemplate", template)).content());
  }
}
