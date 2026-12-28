package com.epam.reportportal.extension.telegram.template;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.comparison.LaunchComparison;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison.FailedTest;
import com.epam.reportportal.extension.telegram.rule.RuleSettings;
import com.epam.reportportal.extension.telegram.sender.MessageBuilder;
import com.epam.reportportal.extension.telegram.utils.TelegramHtml;
import com.epam.ta.reportportal.entity.ItemAttribute;
import com.epam.ta.reportportal.entity.launch.Launch;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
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
    assertEquals(List.of(), message.notes());
  }

  @Test
  void listsFewerTestsFirst() {
    description = "d".repeat(1000);
    LaunchMessage message = fill("{name}\n{description}\n<b>{newFailures.list|50}</b>\nend", 50, 100, LINK);

    assertFits(message);
    assertEquals(List.of("The message is too long for Telegram: newFailures.list is cut to 29 tests"), message.notes());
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
    assertTrue(message.notes().getFirst().contains("newFailures.list is cut to "), message.notes().toString());
  }

  @Test
  void cutsLongValuesAfterList() {
    description = "<&> ".repeat(1000);
    address = "https://example.org/" + "p".repeat(300);
    LaunchMessage message = fill("<a href=\"{attributes.address}\">{name}</a> <i>{description|4000}</i>\n"
        + "{newFailures.list}\n{attributes.notes}", 5, 900, LINK);

    assertFits(message);
    assertTrue(message.text().contains("href=\"" + address + "\""));
    assertEquals("The message is too long for Telegram: newFailures.list is cut to 1 test", message.notes().get(0));
    assertTrue(message.notes().get(1).matches(
        "The message is too long for Telegram: description is cut to \\d{4} characters"), message.notes().toString());
    assertTrue(TelegramHtml.toPlainText(message.text()).length() > 4090);
  }

  @Test
  void saysNothingOfListThatIsNotCut() {
    description = "d".repeat(5000);
    assertEquals(List.of("The message is too long for Telegram: description is cut to 4086 characters"),
        fill("{description|5000}\n{newFailures.list|1}", 5, 2, "").notes());
  }

  @Test
  void neverCutsWhatStandsInTag() {
    description = "d".repeat(1000);
    address = "https://example.org/" + "p".repeat(300);
    LaunchMessage message = fill("<a href=\"{attributes.address}\">{name}</a>" + " {description}".repeat(20), 0, 0, LINK);

    assertFits(message);
    assertTrue(message.text().contains("href=\"" + address + "\""));
    assertEquals(List.of("The message is too long for Telegram: description is cut to 203 characters"), message.notes());
  }

  @Test
  void cutsEndOfTemplateThatIsTooLongItself() {
    LaunchMessage message = fill("<b>" + "&lt;<i>🔥</i>".repeat(1400) + "</b> end", 0, 0, LINK);

    assertEquals(List.of("longer than 4096 characters"), message.problems());
    assertEquals(List.of("The template is too long for Telegram: the end of the message is cut"), message.notes());
    assertEquals(List.of(), TelegramHtml.findProblems(message.text()));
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
    assertEquals(List.of("longer than 32768 bytes with the tags and the links"), TelegramHtml.findProblems(text));
    assertTrue(TelegramHtml.isShortEnough(TelegramHtml.cutEnd(text, "")));
    assertFalse(TelegramHtml.isShortEnough(text));
  }

  private static void assertFits(LaunchMessage message) {
    assertEquals(List.of(), message.problems());
    assertTrue(TelegramHtml.toPlainText(message.text()).length() <= 4096);
    assertTrue(message.text().getBytes(StandardCharsets.UTF_8).length <= 32_768);
  }

  /**
   * @param length of the name of every test
   */
  private LaunchMessage fill(String template, int tests, int length, String link) {
    Launch launch = new Launch(8L);
    launch.setName("Desktop");
    launch.setDescription(description);
    launch.setAttributes(Set.of(new ItemAttribute("address", address, false), new ItemAttribute("notes", "ok", false)));
    List<FailedTest> failed = IntStream.range(0, tests)
        .mapToObj(id -> new FailedTest(StringUtils.rightPad(String.valueOf(id), length, 't'), "1." + id)).toList();
    return new MessageBuilder(Path.of("src/main/resources/message-template/template.txt"), (id, attributes) -> {
      comparisons++;
      return Optional.of(new LaunchComparison(new Launch(5L), failed, 0));
    }, id -> Optional.empty()).build("demo", launch, link, RuleSettings.of(Map.of("messageTemplate", template)));
  }
}
