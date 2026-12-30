package com.epam.reportportal.extension.telegram.command;

import static com.epam.reportportal.extension.telegram.TestSpeed.runQuickly;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.comparison.LaunchComparison;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison.FailedTest;
import com.epam.reportportal.extension.telegram.template.TelegramHtml;
import com.epam.reportportal.rules.exception.ReportPortalException;
import com.epam.ta.reportportal.entity.ItemAttribute;
import com.epam.ta.reportportal.entity.launch.Launch;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * Any user of a project may preview any template, so no template may take the memory or the processor of the server, or show
 * what the user must not see.
 */
class PreviewLimitsTest extends PreviewFixture {

  private static final String TOO_LONG = "the message is too long: the template repeats long values too many times";

  private Set<ItemAttribute> attributes = Set.of();

  @Override
  Launch launch() {
    Launch launch = super.launch();
    launch.setAttributes(attributes);
    return launch;
  }

  /**
   * As many attributes as ReportPortal takes, each as long as it takes. The whole text would have 750 million characters.
   */
  @Test
  void refusesMessageOfRepeatedValues() {
    attributes = IntStream.range(0, 256).mapToObj(id -> new ItemAttribute("key" + id, "\"".repeat(512), false))
        .collect(Collectors.toSet());
    Map<String, Object> result = runQuickly("many long values",
        () -> preview(5, "{name}: " + "{attributes|999999}".repeat(950), 1L));

    assertEquals(List.of(TOO_LONG), result.get("problems"));
    String beginning = (String) result.get("message");
    assertTrue(beginning.startsWith("Desktop &lt;1&gt;: key0:&quot;&quot;"), beginning.substring(0, 50));
    assertTrue(TelegramHtml.isShortEnough(beginning));

    result = runQuickly("a text to copy", () -> preview(5, Map.of("messageTemplate", "x", "triage", true, "triageText",
        "{attributes|999999}".repeat(950)), 1L));
    assertEquals(List.of("x", List.of(), List.of("The text to copy is too long for Telegram and is left out")),
        List.of(result.get("message"), result.get("problems"), result.get("notes")));
  }

  /**
   * A line of a rule may repeat the name of a test. Such a line would not fit into any message.
   */
  @Test
  void writesUsualLineInsteadOfHugeOne() {
    List<FailedTest> failed = IntStream.range(0, 4000).mapToObj(id -> new FailedTest(id + "\"".repeat(1020), "1.2"))
        .toList();
    comparison = () -> Optional.of(new LaunchComparison(new Launch(4L), failed, 0));
    Map<String, Object> result = runQuickly("long lines", () -> preview(5, Map.of("messageTemplate",
        "{newFailures.list|4096}", "failureLine", "{name}".repeat(166)), 1L));

    assertEquals(List.of(), result.get("problems"));
    assertEquals(List.of("The message is too long for Telegram: newFailures.list is cut to 3 tests"), result.get("notes"));
    assertEquals(List.of("• 0", "• 1", "• 2", "… +"),
        ((String) result.get("message")).lines().map(line -> line.substring(0, 3)).toList());
  }

  /**
   * An option may take away the text of a long value, so the message never gets long enough to stop.
   */
  @Test
  void choosesTextForLongValueOnce() {
    attributes = IntStream.range(0, 256).mapToObj(id -> new ItemAttribute("key" + id, "\"".repeat(512), false))
        .collect(Collectors.toSet());
    List<FailedTest> failed = IntStream.range(0, 1000).mapToObj(id -> new FailedTest(id + "\"".repeat(1020), "1.2"))
        .toList();
    comparison = () -> Optional.of(new LaunchComparison(new Launch(4L), failed, 0));
    for (String place : List.of("{newFailures.list|*=}", "{newFailures.list|*no such test*=a|*=}", "{attributes|*=}",
        "{description|*=}", "{link|*=}")) {
      Map<String, Object> result = runQuickly(place, () -> preview(5, Map.of("messageTemplate",
          "a".repeat(4200) + place.repeat(15_000 / place.length()), "failureLine", "{name}".repeat(30), "launchLink",
          "x".repeat(2048)), 1L));
      assertEquals(List.of("longer than 4096 characters"), result.get("problems"), place);
    }
  }

  @Test
  void choosesTextForNameOfTestOnce() {
    List<FailedTest> failed = IntStream.range(0, 4096).mapToObj(id -> new FailedTest(id + "\"".repeat(1010), "1.2"))
        .toList();
    comparison = () -> Optional.of(new LaunchComparison(new Launch(4L), failed, 0));
    for (String place : List.of("{name|*=}", "{link|*=}")) {
      Map<String, Object> result = runQuickly(place, () -> preview(5, Map.of("messageTemplate", "{newFailures.list|4096}",
          "failureLine", "x" + place.repeat(110), "launchLink", "https://rp.example/" + "x".repeat(2000)), 1L));
      assertEquals(List.of(), result.get("problems"));
      assertTrue(((String) result.get("message")).startsWith("x\nx\nx"), place);
    }
  }

  /**
   * For an unknown name a similar one is looked for among all the names of the launch.
   */
  @Test
  void explainsFirstMistakesOnly() {
    attributes = IntStream.range(0, 256).mapToObj(id -> new ItemAttribute("a" + id + ".b".repeat(250), "v", false))
        .collect(Collectors.toSet());
    String template = IntStream.range(0, 1800).mapToObj(id -> "{b.b" + id + "}").collect(Collectors.joining());
    Map<String, Object> result = runQuickly("many unknown names", () -> preview(5, template, 1L));
    List<?> problems = (List<?>) result.get("problems");
    assertTrue(problems.contains("there are 1790 more mistakes in braces"), problems.toString());
    assertTrue(problems.size() <= 12, problems.toString());
  }

  @Test
  void comparesLongTextsByTheirBeginnings() {
    attributes = IntStream.range(0, 256).mapToObj(id -> new ItemAttribute("k", "1.".repeat(250) + id, false))
        .collect(Collectors.toSet());
    Map<String, Object> result = runQuickly("long versions", () -> preview(5, Map.of("condition",
        "{attributes.k} < {attributes.k}" + " or {attributes.k} < {attributes.k}".repeat(560)), 1L));
    assertEquals(List.of(false, ""), List.of(result.get("isDue"), result.get("conditionProblem")));
  }

  /**
   * The launches are compared by the attributes of the agents too, but ReportPortal shows those to nobody.
   */
  @Test
  void hidesValueOfSystemAttributeInNote() {
    attributes = Set.of(new ItemAttribute("agent", "internal-host", true), new ItemAttribute("os", "linux", false),
        new ItemAttribute("os", "secret-os", true), new ItemAttribute("branch", "main", false));
    Map<String, Object> result = preview(5, Map.of("messageTemplate", "x{newFailures}", "comparedBy",
        List.of("agent", "os", "branch", "none")), 1L);
    assertEquals(List.of("There is nothing to compare with: the project has no earlier finished launch \"Desktop <1>\" with "
        + "the same agent and the same os and branch main and none not set"), result.get("notes"));
  }

  @Test
  void refusesTooLongAddress() {
    preview(5, Map.of("launchLink", "x".repeat(2048)), 1L);
    assertThrows(ReportPortalException.class, () -> preview(5, Map.of("launchLink", "x".repeat(2049)), 1L));
  }

  @Test
  void suggestsNoKeyForHugeOne() {
    attributes = IntStream.range(0, 256).mapToObj(id -> new ItemAttribute(id + "k".repeat(500), "v", false))
        .collect(Collectors.toSet());
    String key = "a".repeat(19_000);
    Map<String, Object> result = runQuickly("a long key",
        () -> preview(5, Map.of("messageTemplate", "{" + key + "}", "condition", "{" + key + "} > 1"), 1L));
    String problem = "there is no value \"" + "a".repeat(100) + "…\"";
    assertEquals(List.of(problem, "longer than 4096 characters"),
        ((List<?>) result.get("problems")).stream().map(String::valueOf).sorted(Comparator.reverseOrder()).toList());
    assertEquals(problem, result.get("conditionProblem"));
  }

  @Test
  void namesTooLongCondition() {
    assertEquals("", preview(5, Map.of("condition", "1 < 2" + " or 1 < 2".repeat(2221)), 1L).get("conditionProblem"));
    Map<String, Object> result = runQuickly("a million digits",
        () -> preview(5, Map.of("condition", "\"1\" < \"" + "9".repeat(1_000_000) + "\""), 1L));
    assertEquals(List.of(false, "the condition is longer than 20000 characters"),
        List.of(result.get("isDue"), result.get("conditionProblem")));
  }

  @Test
  void comparesByTwentyAttributes() {
    List<String> keys = IntStream.range(0, 21).mapToObj(id -> "key" + id).toList();
    Map<String, Object> result = preview(5, Map.of("messageTemplate", "x{fixed}", "comparedBy", keys), 1L);
    assertEquals(List.of("the launches are compared by at most 20 attributes, not 21"), result.get("problems"));
    assertEquals(keys.subList(0, 20), ((Map<?, ?>) result.get("settings")).get("comparedBy"));
    String notes = String.valueOf(result.get("notes"));
    assertTrue(notes.contains("key19 not set") && !notes.contains("key20"), notes);

    result = preview(5, Map.of("messageTemplate", "x", "comparedBy", keys.subList(0, 20)), 1L);
    assertEquals(List.of(), result.get("problems"));
  }
}
