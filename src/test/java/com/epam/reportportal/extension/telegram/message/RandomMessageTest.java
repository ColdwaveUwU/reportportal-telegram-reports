package com.epam.reportportal.extension.telegram.message;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.TestLaunches;
import com.epam.reportportal.extension.telegram.TestMessages;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison.FailedTest;
import com.epam.reportportal.extension.telegram.launch.ReportedLaunch;
import com.epam.reportportal.extension.telegram.rule.RuleDetails;
import com.epam.ta.reportportal.entity.ItemAttribute;
import com.epam.ta.reportportal.entity.launch.Launch;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * Builds messages from random templates and values with a fixed seed, and checks them as strictly as Telegram does.
 */
class RandomMessageTest {

  private static final List<String> VALUES = List.of("<", ">", "&", "\"", "'", "{", "}", "$", "$1", "\\", "\\1", "[", "]",
      "{name}", "{#name}", "{/name}", "{name?}", "</b>", "<b>", "&amp;", "&lt;", "&#123;", "&#60;", "🔥", "👨‍👩‍👧", "é", "Я",
      "\n", " ", "|", "=", "word", "0", "</code>", " href=\"\"", "…");
  private static final List<String> KEYS = List.of("name", "description", "attributes.branch", "attributes.none",
      "newFailures", "newFailures.list", "newFailures.list|50", "newFailures.list|1", "description|200", "description|4000",
      "description|1", "passingRate", "passingRate|0", "status|FAILED=🔴|*=ok", "statistics$executions$failed", "link",
      "previous.number", "previous.name", "startTime|dd.MM.yyyy HH:mm Europe/Berlin", "duration|H:mm", "attributes",
      "statistics$executions$skipped", "description|*x*=<b>x</b>|*=y");
  private static final List<String> TEXTS = List.of("text ", "🔥", "\n", "\n\n", "&lt;", "&#123;", "[", "]", " - ", "$", "\\",
      "it's", "&#128293;");

  private final Random random = new Random(20261228);

  @Test
  void isTakenByTelegramWhateverLaunchHas() {
    int good = 0;
    for (int number = 0; number < 600; number++) {
      String template = createTemplate(3);
      Map<String, Object> details = Map.of("messageTemplate", template, "triage", random.nextBoolean(), "triageText",
          random.nextBoolean() ? "" : createValue(10) + " {name} {link} {newFailures.list}");
      LaunchMessage message = build(details, launch(), number % 2 == 0 ? 3 : 100);
      String what = "template: " + details + "\nmessage: " + message;
      assertTrue(message.text().getBytes(StandardCharsets.UTF_8).length <= 32_768, what);
      String problem = StrictHtml.read(message.text(), new StringBuilder());
      if (message.problems().isEmpty()) {
        good++;
        assertEquals("", problem, what);
      }
      assertTrue(!problem.startsWith("long"), what);
    }
    assertTrue(good > 200, "good messages: " + good);
  }

  @Test
  void showsValuesAsTheyAre() {
    for (int number = 0; number < 500; number++) {
      Launch launch = launch();
      launch.setDescription(createValue(30));
      LaunchMessage message = build(Map.of("messageTemplate", "x{description}x", "triage", true, "triageText",
          "y{description}y"), launch, 0);
      StringBuilder text = new StringBuilder();
      assertEquals("", StrictHtml.read(message.text(), text));
      String copied = launch.getDescription().replace("&#123;", "{");
      assertEquals("x" + launch.getDescription() + "x\n\ny" + copied + "y", text.toString());
    }
  }

  @Test
  void staysWithinLimitAtItsVeryEdge() {
    for (int length = 4090; length < 4100; length++) {
      for (String letter : List.of("a", "&", "🔥")) {
        Launch launch = launch();
        launch.setDescription(letter.repeat(length / letter.length()));
        for (String template : List.of("{description|5000}", "<b>{description|5000}</b>\nend",
            "a".repeat(length))) {
          LaunchMessage message = build(Map.of("messageTemplate", template, "triage", true, "triageText", "/go {link}"),
              launch, 0);
          assertEquals("", StrictHtml.read(message.text(), new StringBuilder()), message.text());
          assertTrue(message.text().endsWith("<code>/go https://rp.example/ui/#demo/launches/all/8</code>"));
        }
      }
    }
  }

  private String createTemplate(int depth) {
    StringBuilder template = new StringBuilder();
    for (int part = random.nextInt(7); part >= 0; part--) {
      template.append(createPart(depth));
    }
    return template.toString();
  }

  private String createPart(int depth) {
    String key = pick(KEYS);
    String name = key.replaceAll("\\|.*", "");
    return switch (random.nextInt(depth > 0 ? 9 : 5)) {
      case 0, 1 -> pick(TEXTS);
      case 2 -> "{" + key + "}";
      case 3 -> "{" + name + "?}";
      case 4 -> "<a href=\"{link}\">{" + name + "}</a>";
      case 5 -> "<b>" + createTemplate(depth - 1) + "</b>";
      case 6 -> "[" + createTemplate(depth - 1) + "{" + name + "?}]";
      case 7 -> "{#" + name + "}" + createTemplate(depth - 1) + "{/" + name + "}";
      default -> pick(TEXTS).repeat(random.nextInt(40) == 0 ? 3000 : 1);
    };
  }

  private String createValue(int parts) {
    return IntStream.range(0, random.nextInt(parts + 1)).mapToObj(index -> pick(VALUES)).collect(Collectors.joining());
  }

  private String pick(List<String> all) {
    return all.get(random.nextInt(all.size()));
  }

  private Launch launch() {
    Launch launch = TestLaunches.launch(8);
    launch.setName(createValue(5) + "n");
    launch.setDescription(createValue(10).repeat(random.nextInt(5) == 0 ? 800 : 1));
    launch.setAttributes(Set.of(new ItemAttribute("branch", createValue(4) + "b", false),
        new ItemAttribute(null, createValue(4) + "c", false)));
    launch.setStatistics(TestLaunches.statistics(Map.of("executions$total", 10, "executions$failed", 3)));
    return launch;
  }

  private LaunchMessage build(Map<String, Object> details, Launch launch, int tests) {
    List<FailedTest> failed = IntStream.range(0, tests)
        .mapToObj(id -> new FailedTest(createValue(12), "1." + id)).toList();
    return TestMessages.builder((id, attributes) -> Optional.of(new LaunchComparison(new Launch(5L), failed, 0)))
        .build(new ReportedLaunch("demo", launch, "https://rp.example/ui/#demo/launches/all/8"),
            RuleDetails.read(details).content());
  }
}
