package com.epam.reportportal.extension.telegram.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.binary.MessageTemplateStore;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison;
import com.epam.reportportal.extension.telegram.event.launch.resolver.AttachmentResolver;
import com.epam.reportportal.rules.exception.ReportPortalException;
import com.epam.ta.reportportal.entity.ItemAttribute;
import com.epam.ta.reportportal.entity.launch.Launch;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

class PreviewMessageCommandTest {

  private Supplier<Optional<LaunchComparison>> comparison = Optional::empty;
  private final PreviewMessageCommand command = new PreviewMessageCommand(
      id -> id == 5 ? Optional.of(launch()) : Optional.empty(),
      () -> new AttachmentResolver(new MessageTemplateStore("src/main/resources"),
          (launchId, attributes) -> comparison.get()));

  @Test
  void buildsMessageOfTemplate() {
    Map<String, Object> result = preview(5, "<b>{name}</b> in {project}", 1L);

    assertEquals("<b>Desktop &lt;1&gt;</b> in demo", result.get("message"));
    assertEquals(19, result.get("length"));
    assertEquals(List.of(), result.get("problems"));
  }

  @Test
  void showsDefaultMessageForEmptyTemplate() {
    assertTrue(((String) preview("5", "", 1L).get("message")).startsWith("<b>LAUNCH FINISHED:</b>"));
  }

  @Test
  void namesWhatTelegramRefuses() {
    assertEquals(List.of("unsupported tag <h1>", "unsupported tag </h1>", "<b> is not closed", "a bare < (write &lt;)"),
        preview(5, "<h1>x</h1> <b> a < b", 1L).get("problems"));
    assertEquals(List.of("unexpected </b>", "unexpected </i>"), preview(5, "<b><i>x</b></i>", 1L).get("problems"));
    assertEquals(List.of("longer than 4096 characters"), preview(5, "x".repeat(4097), 1L).get("problems"));
    assertEquals(List.of("the message is empty"), preview(5, "<b>{description}</b>", 1L).get("problems"));
    assertEquals(List.of(), preview(5, "<span class=\"tg-spoiler\">x</span> <tg-emoji emoji-id=\"1\">x</tg-emoji> "
        + "<tg-time unix=\"1647531900\" format=\"t\">x</tg-time><blockquote expandable>x</blockquote>", 1L).get("problems"));
    assertEquals(List.of("unsupported tag <span style=\"color:red\">", "unexpected </span>"),
        preview(5, "<span style=\"color:red\">x</span>", 1L).get("problems"));
  }

  @Test
  void namesWhatStaysUnfilled() {
    assertEquals(List.of("there is no value \"failed\", did you mean \"statistics$executions$failed\"?",
        "there is no value \"weather\"", "#name is not closed", "/id closes nothing"),
        preview(5, "{failed} {weather?} {#name} {/id}", 1L).get("problems"));
    assertEquals(List.of("\"dd.MM\" is no format for \"statistics$executions$skipped\""),
        preview(5, "{name|7}\n{statistics$executions$skipped?|dd.MM}", 1L).get("problems"));
  }

  @Test
  void listsValuesOfLaunch() {
    Map<String, Object> result = preview(5, "{name}", 1L);

    Map<?, ?> values = (Map<?, ?>) result.get("values");
    assertEquals("Desktop <1>", values.get("name"));
    assertEquals("windows", values.get("attributes.platform"));
    assertEquals("", values.get("previous.number"));
    assertEquals(List.of(), result.get("notes"));
  }

  @Test
  void explainsHiddenComparison() {
    String template = "Failed[, new {newFailures?}]";

    assertEquals(List.of("There is nothing to compare with: the project has no earlier finished launch \"Desktop <1>\" with "
        + "platform windows and provider not set"), preview(5, template, 1L).get("notes"));
    assertEquals(List.of(), preview(5, "Failed", 1L).get("notes"));

    comparison = () -> Optional.of(new LaunchComparison(new Launch(4L), List.of(), 0));
    assertEquals(List.of(), preview(5, template, 1L).get("notes"));

    comparison = () -> {
      throw new IllegalStateException("no database");
    };
    assertEquals(List.of("There is no comparison: it failed, the reason is in the log of service-api"),
        preview(5, template, 1L).get("notes"));
  }

  @Test
  void tellsWhetherConditionIsMet() {
    Map<String, Object> met = preview(5, Map.of("condition", "{attributes.platform} = windows"), 1L);
    assertEquals(List.of(true, ""), List.of(met.get("isDue"), met.get("conditionProblem")));
    assertEquals(false, preview(5, Map.of("condition", "{fixed} > 0"), 1L).get("isDue"));
    assertEquals(true, preview(5, Map.of(), 1L).get("isDue"));

    Map<String, Object> wrong = preview(5, Map.of("condition", "{fixed} >"), 1L);
    assertEquals(List.of(false, "a value is missing at the end"),
        List.of(wrong.get("isDue"), wrong.get("conditionProblem")));
  }

  @Test
  void namesAttributesOfRuleInNote() {
    Map<String, Object> details = Map.of("messageTemplate", "{fixed}", "comparedBy", List.of("suite", "platform?"));
    assertEquals(List.of("There is nothing to compare with: the project has no earlier finished launch \"Desktop <1>\" with "
        + "suite not set"), preview(5, details, 1L).get("notes"));
    assertEquals(List.of("There is nothing to compare with: the project has no earlier finished launch \"Desktop <1>\""),
        preview(5, Map.of("messageTemplate", "{fixed}", "comparedBy", List.of()), 1L).get("notes"));
  }

  @Test
  void checksRuleWithoutLaunch() {
    Map<String, Object> result = preview("", Map.of("condition", "{fixed} >", "messageTemplate", "{nmae}"), 1L);

    assertEquals("a value is missing at the end", result.get("conditionProblem"));
    assertEquals(List.of("there is no value \"nmae\", did you mean \"name\"?"), result.get("problems"));
    assertTrue(((Map<?, ?>) result.get("values")).keySet().containsAll(List.of("name", "passingRate", "fixed",
        "previous.number")));
    assertEquals(List.of(), result.get("notes"));
  }

  @Test
  void refusesTooLongTemplate() {
    assertEquals(List.of("the template is longer than 20000 characters"),
        preview(5, "[".repeat(20_001), 1L).get("problems"));
  }

  @Test
  void namesEqualProblemsOnce() {
    assertEquals(List.of("there is no value \"newFailure\", did you mean \"newFailures\"?"),
        preview(5, "{#newFailure}x{/newFailure}", 1L).get("problems"));
  }

  @Test
  void hidesLaunchOfAnotherProject() {
    assertThrows(ReportPortalException.class, () -> preview(5, "x", 2L));
    assertThrows(ReportPortalException.class, () -> preview(6, "x", 1L));
    assertThrows(ReportPortalException.class, () -> preview("last", "x", 1L));
  }

  private Map<String, Object> preview(Object launchId, String template, Long projectId) {
    return preview(launchId, Map.of("messageTemplate", template), projectId);
  }

  private Map<String, Object> preview(Object launchId, Map<String, Object> details, Long projectId) {
    Map<String, Object> params = new HashMap<>(details);
    params.putAll(Map.of("projectId", projectId, "projectName", "demo"));
    params.put("launchId", launchId);
    return command.executeCommand(params);
  }

  private static Launch launch() {
    Launch launch = new Launch(5L);
    launch.setProjectId(1L);
    launch.setName("Desktop <1>");
    launch.setAttributes(Set.of(new ItemAttribute("platform", "windows", false)));
    return launch;
  }
}
