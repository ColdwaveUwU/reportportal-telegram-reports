package com.epam.reportportal.extension.telegram.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.comparison.LaunchComparison;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison.FailedTest;
import com.epam.reportportal.extension.telegram.sender.MessageBuilder;
import com.epam.reportportal.rules.exception.ReportPortalException;
import com.epam.ta.reportportal.commons.ReportPortalUser;
import com.epam.ta.reportportal.entity.ItemAttribute;
import com.epam.ta.reportportal.entity.enums.LaunchModeEnum;
import com.epam.ta.reportportal.entity.launch.Launch;
import com.epam.ta.reportportal.entity.project.ProjectRole;
import com.epam.ta.reportportal.entity.user.UserRole;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

class PreviewMessageCommandTest {

  private Supplier<Optional<LaunchComparison>> comparison = Optional::empty;
  private ReportPortalUser user = user(UserRole.USER, ProjectRole.OPERATOR);
  private LaunchModeEnum mode = LaunchModeEnum.DEFAULT;
  private String launchDescription;
  private final PreviewMessageCommand command = new PreviewMessageCommand(
      id -> id == 5 ? Optional.of(launch()) : Optional.empty(),
      () -> new MessageBuilder(Path.of("src/main/resources/message-template/template.txt"),
          (launchId, attributes) -> comparison.get(), id -> Optional.empty()), () -> user);

  @Test
  void hidesDebugLaunchFromOperator() {
    preview(5, "x", 1L);
    mode = LaunchModeEnum.DEBUG;
    assertThrows(ReportPortalException.class, () -> preview(5, "x", 1L));
    assertEquals("", preview("", "x", 1L).get("conditionProblem"));
    for (ReportPortalUser allowed : List.of(user(UserRole.USER, ProjectRole.CUSTOMER),
        user(UserRole.USER, ProjectRole.MEMBER), user(UserRole.ADMINISTRATOR, ProjectRole.OPERATOR))) {
      user = allowed;
      assertEquals("x", preview(5, "x", 1L).get("message"));
    }
  }

  @Test
  void tellsSettingsInEffect() {
    Map<String, Object> set = Map.of("comparedBy", List.of("browser"), "analysisQuietMinutes", 0.5, "analysisLimitMinutes",
        10, "timeZone", "Europe/Moscow", "language", "ru", "failureLine", "- {name}");
    assertEquals(Map.of("comparedBy", List.of("browser"), "analysisQuietMinutes", 0.5, "analysisLimitMinutes", 10.0,
        "timeZone", "Europe/Moscow", "language", "ru", "failureLine", "- {name}"), preview(5, set, 1L).get("settings"));

    Map<String, Object> result = preview("", Map.of(), 1L);
    assertEquals(4096, result.get("limit"));
    assertEquals(Map.of("comparedBy", List.of("platform", "provider", "version?"), "analysisQuietMinutes", 3.0,
        "analysisLimitMinutes", 30.0, "timeZone", "UTC", "language", "en", "failureLine",
        "• <a href=\"{link}\">{name}</a>"), result.get("settings"));
  }

  @Test
  void namesWrongSettings() {
    Map<String, Object> result = preview(5, Map.of("messageTemplate", "x", "timeZone", "MSK", "language", "russian",
        "failureLine", "{path}"), 1L);
    assertEquals(List.of("there is no time zone \"MSK\"", "there is no language \"russian\"",
        "the line of a failed test: only name and link are known, not \"path\""), result.get("problems"));
  }

  @Test
  void isDueWhenComparisonOfConditionFails() {
    comparison = () -> {
      throw new IllegalStateException("no database");
    };
    Map<String, Object> result = preview(5, Map.of("condition", "{newFailures} > 0"), 1L);
    assertEquals(true, result.get("isDue"));
    assertEquals(List.of("There is no comparison: it failed, the reason is in the log of service-api"), result.get("notes"));
  }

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
  void givesDefaultTemplateAsItIsWritten() throws IOException {
    String template = (String) preview("", "{name}", 1L).get("defaultTemplate");
    assertEquals(Files.readString(Path.of("src/main/resources/message-template/template.txt")), template);
    assertEquals(template, preview(5, "", 1L).get("defaultTemplate"));

    for (Object launchId : List.of(5, "")) {
      Map<String, Object> byDefault = preview(launchId, "", 1L);
      assertEquals(byDefault, preview(launchId, template, 1L));
      assertEquals(List.of(), byDefault.get("problems"));
    }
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
   * A tag that Telegram does not know would cost the whole message, and the value of a launch may look like a key.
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

    details.put("triageReply", "Done: {name}");
    assertEquals("Done: Desktop &lt;1&gt;", preview(5, details, 1L).get("message"));
    details.put("triageReply", byDefault.get("defaultReply"));
    assertEquals(byDefault.get("message"), preview(5, details, 1L).get("message"));
  }

  private static Map<String, Object> triage(String template, String text) {
    return Map.of("messageTemplate", template, "triage", true, "triageText", text);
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

  private static ReportPortalUser user(UserRole role, ProjectRole projectRole) {
    return ReportPortalUser.userBuilder().withUserName("tester").withPassword("").withAuthorities(Set.of())
        .withUserId(1L).withActive(true).withUserRole(role).withEmail("tester@example.com")
        .withProjectDetails(Map.of("p", new ReportPortalUser.ProjectDetails(1L, "p", projectRole))).build();
  }

  private Launch launch() {
    Launch launch = new Launch(5L);
    launch.setProjectId(1L);
    launch.setMode(mode);
    launch.setName("Desktop <1>");
    launch.setDescription(launchDescription);
    launch.setAttributes(Set.of(new ItemAttribute("platform", "windows", false)));
    return launch;
  }
}
