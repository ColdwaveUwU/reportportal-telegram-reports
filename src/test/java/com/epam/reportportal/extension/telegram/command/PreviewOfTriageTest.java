package com.epam.reportportal.extension.telegram.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.comparison.LaunchComparison;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison.FailedTest;
import com.epam.ta.reportportal.entity.enums.StatusEnum;
import com.epam.ta.reportportal.entity.launch.Launch;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class PreviewOfTriageTest extends PreviewFixture {

  @Test
  void endsWithTextToCopy() {
    Map<String, Object> details = Map.of("messageTemplate", "{name}\n{description?}\n", "triage", true, "launchLink",
        "https://rp.example/ui/?a=1&b=2#demo/5", "triageText",
        "{attributes.none?}\n/check <{link}>\non \"{attributes.platform}\"");
    Map<String, Object> result = preview(5, details, 1L);

    assertEquals("""
        Desktop &lt;1&gt;

        <code>/check &lt;https://rp.example/ui/?a=1&amp;b=2#demo/5&gt;
        on &quot;windows&quot;</code>""", result.get("message"));
    assertEquals(List.of(), result.get("problems"));

    Map<String, Object> off = new HashMap<>(details);
    off.remove("triage");
    assertEquals("Desktop &lt;1&gt;", preview(5, off, 1L).get("message"));
  }

  /**
   * There is nothing to investigate in such a launch. The reply is the same for any launch.
   */
  @Test
  void messageAboutPassedLaunchHasNothingToCopy() {
    Map<String, Object> details = new HashMap<>(triage("{name}", "/check"));
    details.putAll(Map.of("passedTemplate", "fine", "triageReply", "done"));
    assertEquals("Desktop &lt;1&gt;\n\n<code>/check</code>", preview(5, details, 1L).get("message"));
    status = StatusEnum.PASSED;
    assertEquals("fine", preview(5, details, 1L).get("message"));
    details.put("reply", true);
    assertEquals("done", preview(5, details, 1L).get("message"));
  }

  @Test
  void textToCopyIsNoMessageByItself() {
    Map<String, Object> result = preview(5, triage("<b>{description}</b>", "/check {link}"), 1L);
    assertEquals("<b></b>", result.get("message"));
    assertEquals(List.of("the message is empty"), result.get("problems"));

    assertEquals("x", preview(5, triage("x", ""), 1L).get("message"));
    assertEquals("x", preview(5, triage("x", "in {attributes.none?}"), 1L).get("message"));
    assertEquals(List.of("there is no value \"lnk\", did you mean \"link\"?"),
        preview(5, triage("x", "/check {lnk}"), 1L).get("problems"));
  }

  /**
   * An unknown tag would spoil the whole message, and a value of the launch may look like a key.
   */
  @Test
  void textToCopyIsPlain() {
    launchDescription = "{name} <1>";
    comparison = () -> Optional.of(new LaunchComparison(new Launch(4L), List.of(new FailedTest("a <b>", "1.2")), 0));
    Map<String, Object> details = new HashMap<>(triage("x", "run ${LAUNCH:-<id>} {\"id\": {id}} &#123;name} {description}\n"
        + "{newFailures.list}"));
    details.put("launchLink", "https://rp.example/5");
    Map<String, Object> result = preview(5, details, 1L);

    assertEquals("x\n\n<code>run $&#123;LAUNCH:-&lt;id&gt;} &#123;&quot;id&quot;: 5} &#123;name} &#123;name} &lt;1&gt;\n"
        + "• a &lt;b&gt;</code>", result.get("message"));
    assertEquals(List.of("there is no value \"LAUNCH:-<id>\", did you mean \"id\"?"), result.get("problems"));
  }

  @Test
  void keepsTextToCopyInLongMessage() {
    launchDescription = "long ".repeat(2000);
    Map<String, Object> shortened = preview(5, triage("{description}", "/check {id}"), 1L);
    assertEquals(List.of(), shortened.get("problems"));
    Map<String, Object> cut = preview(5, triage("<b>" + "long ".repeat(1000) + "</b>", "/check {id}"), 1L);
    assertEquals(List.of("longer than 4096 characters"), cut.get("problems"));
    for (Map<String, Object> result : List.of(shortened, cut)) {
      assertTrue(((String) result.get("message")).matches("(?s).*…(</b>)?\n\n<code>/check 5</code>"), result.toString());
      assertTrue((int) result.get("length") <= 4096, result.get("length").toString());
    }

    Map<String, Object> braces = preview(5, triage("y".repeat(2500), "{\"a\":{}}".repeat(150)), 1L);
    assertEquals(List.of(), braces.get("problems"), "a brace is one character, though it is written by its number");
    assertEquals(2500 + 2 + 8 * 150, braces.get("length"));
    assertTrue(((String) braces.get("message")).startsWith("y".repeat(2500)), "nothing is cut");

    Map<String, Object> without = preview(5, triage("x", "long ".repeat(500)), 1L);
    assertEquals("x", without.get("message"));
    assertEquals(List.of("The text to copy is too long for Telegram and is left out"), without.get("notes"));
  }

  @Test
  void showsReplyOfRule() throws IOException {
    Map<String, Object> details = new HashMap<>(triage("{name}", "/check"));
    details.put("reply", true);
    Map<String, Object> byDefault = preview(5, details, 1L);
    assertEquals("✅ <b>Triage is done:</b> <a>Desktop &lt;1&gt; #</a>", byDefault.get("message"));
    assertEquals(List.of(), byDefault.get("problems"));
    assertEquals(Files.readString(Path.of("src/main/resources/message-template/reply.txt")), byDefault.get("defaultReply"));

    details.put("reply", "true");
    assertEquals(byDefault, preview(5, details, 1L), "a flag may come as a text");
    details.put("triageReply", "Done: {name}");
    assertEquals("Done: Desktop &lt;1&gt;", preview(5, details, 1L).get("message"));
    details.put("triageReply", byDefault.get("defaultReply"));
    assertEquals(byDefault.get("message"), preview(5, details, 1L).get("message"));
  }

  private static Map<String, Object> triage(String template, String text) {
    return Map.of("messageTemplate", template, "triage", true, "triageText", text);
  }

  /**
   * The notes follow the order of building. The note of the condition is the last one.
   */
  @Test
  void keepsOrderOfNotes() {
    String missing = "There is nothing to compare with: the project has no earlier finished launch \"Desktop <1>\"";
    String copied = "The text to copy is too long for Telegram and is left out";
    String cut = "The message is too long for Telegram: description is cut to 4096 characters";
    launchDescription = "d".repeat(5000);
    String long4000 = "x".repeat(4000);
    assertNotes(List.of(copied, missing, cut), "{fixed}{description|5000}", long4000, "");
    assertNotes(List.of(missing, copied, cut), "{fixed}{description|5000}", long4000 + "{fixed}", "");
    assertNotes(List.of(cut, missing), "{description|5000}{#rerun}{fixed}{/rerun}", "", "");
    assertNotes(List.of(cut, missing), "{description|5000}", "", "{fixed} > 0");
    assertNotes(List.of(missing, cut), "{fixed}{description|5000}", "", "{fixed} > 0");
    assertNotes(List.of(cut), "{description|5000}", "", "");
    assertNotes(List.of(missing, "The template is too long for Telegram: the end of the message is cut"),
        "x".repeat(5000) + "{#rerun}{fixed}{/rerun}", "", "");
  }

  private void assertNotes(List<String> expected, String template, String text, String condition) {
    Map<String, Object> details = new HashMap<>(triage(template, text));
    details.putAll(Map.of("condition", condition, "comparedBy", List.of()));
    assertEquals(expected, preview(5, details, 1L).get("notes"));
  }

  @Test
  void countsTextToCopyInLengthOfTemplate() {
    assertEquals(List.of("the template is longer than 20000 characters"),
        preview(5, triage("[".repeat(10_000), "[".repeat(10_001)), 1L).get("problems"));
    assertEquals(List.of("longer than 4096 characters"),
        preview(5, triage("[".repeat(10_000), "[".repeat(10_000)), 1L).get("problems"));
  }
}
