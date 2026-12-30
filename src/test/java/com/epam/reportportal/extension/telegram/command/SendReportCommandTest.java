package com.epam.reportportal.extension.telegram.command;

import static com.epam.reportportal.extension.telegram.TestSecrets.SECRETS;
import static com.epam.reportportal.extension.telegram.TestUsers.user;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.TestLog;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison.FailedTest;
import com.epam.reportportal.extension.telegram.rule.RuleDetails;
import com.epam.reportportal.rules.exception.ReportPortalException;
import com.epam.ta.reportportal.commons.ReportPortalUser;
import com.epam.ta.reportportal.entity.enums.StatusEnum;
import com.epam.ta.reportportal.entity.project.ProjectRole;
import com.epam.ta.reportportal.entity.user.UserRole;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SendReportCommandTest extends SendingFixture {

  @Test
  void sendsToEveryRuleTheLaunchFitsWhateverItsCondition() {
    Map<String, Object> result = send(Map.of("launchId", 5));

    assertEquals(List.of("desktop"), result.get("sent"));
    assertEquals(Map.of("nothing to say", "the message is empty"), result.get("failed"));
    assertEquals(List.of("key 1: rule of Desktop"), sent);
  }

  @Test
  void sendsByRuleWhetherItIsAutomaticOrNot() {
    for (boolean automatic : new boolean[]{false, true}) {
      settings.put("automatic", automatic);
      assertEquals(List.of("desktop"), send(Map.of("launchId", 5)).get("sent"));
      assertEquals(List.of("desktop"), send(Map.of("launchId", 5, "ruleId", 1)).get("sent"));
    }
  }

  @Test
  void sendsGivenTextToChosenRule() {
    assertEquals(List.of("mobile"),
        send(Map.of("launchId", "5", "ruleId", 2, "text", "<b>Reviewed</b> {name}")).get("sent"));
    assertEquals(List.of("key 2: <b>Reviewed</b> Desktop"), sent);
  }

  @Test
  void namesNewChatToManagersOnly() {
    refusal = "{\"parameters\":{\"migrate_to_chat_id\":-1001234567890}}";
    String answer = "Telegram answered 400 {\"parameters\":{\"migrate_to_chat_id\":%1$s}}: the group has a new id, set %1$s "
        + "in the rule";
    Map<ProjectRole, String> answers = Map.of(ProjectRole.PROJECT_MANAGER, answer.formatted("-1001234567890"),
        ProjectRole.MEMBER, answer.formatted("***") + " (a manager of the project is told the id)");
    answers.forEach((role, told) -> {
      user = user(UserRole.USER, role, 1L);
      assertEquals(Map.of("desktop", told), send(Map.of("launchId", 5, "ruleId", 1)).get("failed"));
    });
  }

  @Test
  void doesNotSendMessageWithProblems() {
    assertEquals(Map.of("desktop", "<b> is not closed; there is no value \"failed\", did you mean "
            + "\"statistics$executions$failed\"?", "nothing to say", "<b> is not closed; there is no value \"failed\", "
            + "did you mean \"statistics$executions$failed\"?"),
        send(Map.of("launchId", 5, "text", "<b>x {failed}")).get("failed"));
    assertEquals(List.of(), sent);
  }

  @Test
  void buildsMessageWithSettingsOfRule() {
    comparisons.put(List.of("branch"), new LaunchComparison(launch(4L, 1L), List.of(), 0));
    settings.put("comparedBy", List.of("branch"));
    settings.put("messageTemplate", "after {previous.name?}, new failures: {newFailures}");

    assertEquals(Map.of("sent", List.of("desktop"), "failed", Map.of()), send(Map.of("launchId", 5, "ruleId", 1)));
    assertEquals(List.of("key 1: after Desktop, new failures: 0"), sent);
  }

  @Test
  void messageThatIsNotBuiltDoesNotStopTheOthers() {
    settings.put("messageTemplate", "{description}{newFailures.list}");
    comparisons.put(RuleDetails.read(Map.of()).content().comparedBy(),
        new LaunchComparison(launch(4L, 1L), List.of(new FailedTest("no path", null)), 0));

    Map<String, Object> result = send(Map.of("launchId", 5, "launchLink", "https://rp.example/5"));

    assertEquals(Set.of("desktop", "nothing to say"), ((Map<?, ?>) result.get("failed")).keySet());
    assertEquals(List.of("mobile"), send(Map.of("launchId", 5, "ruleId", 2)).get("sent"));
  }

  @Test
  void namesRuleTelegramRefuses() {
    refusal = "chat not found";

    Map<String, Object> result = send(Map.of("launchId", 5, "ruleId", 1));

    assertEquals(List.of(), result.get("sent"));
    assertTrue(String.valueOf(((Map<?, ?>) result.get("failed")).get("desktop")).contains("chat not found"),
        result.toString());
  }

  /**
   * The rules with a bad message come first, then the rules that Telegram has refused.
   */
  @Test
  void namesFailedRulesInOrder() {
    refusal = "chat not found";
    assertEquals(List.of("nothing to say", "desktop"),
        List.copyOf(((Map<?, ?>) send(Map.of("launchId", 5)).get("failed")).keySet()));
  }

  @Test
  void refusalOfOneChatDoesNotStopTheOthers() {
    refusedChat = "1";
    refusal = "chat not found";
    for (int status : new int[]{400, 403, 429, 500}) {
      refusalStatus = status;
      Map<String, Object> result = send(Map.of("launchId", 5, "text", "{name}"));
      assertEquals(List.of("nothing to say"), result.get("sent"));
      assertEquals(Map.of("desktop", "Telegram answered " + status + " chat not found"), result.get("failed"));
    }
  }

  @Test
  void saysWhenToTryAgainAndDoesNotWait() {
    refusal = "{\"parameters\":{\"retry_after\":35}}";
    refusalStatus = 429;

    Map<?, ?> failed = (Map<?, ?>) send(Map.of("launchId", 5, "ruleId", 1)).get("failed");

    assertEquals("Telegram answered 429 " + refusal + ": try again in 35 seconds", failed.get("desktop"));
    assertEquals(1, tries);
  }

  @Test
  void triesOnceWhenTelegramIsNotReached() {
    isUnreachable = true;
    Map<String, Object> result = send(Map.of("launchId", 5, "text", "{name}"));

    String reason = "Telegram is not reached: ConnectException";
    assertEquals(Map.of("sent", List.of(), "failed", Map.of("desktop", reason, "nothing to say", reason)), result);
    assertEquals(1, tries);
  }

  @Test
  void onlyWholeTextHasNothingToCopy() {
    settings.putAll(Map.of("triage", true, "triageText", "/check"));
    send(Map.of("launchId", 5, "ruleId", 1, "template", "{name} now"));
    send(Map.of("launchId", 5, "ruleId", 1, "template", " "));
    send(Map.of("launchId", 5, "ruleId", 1, "text", "2 new bugs in {name}", "template", "{name} now"));
    assertEquals(List.of("key 1: Desktop now\n\n<code>/check</code>", "key 1: rule of Desktop\n\n<code>/check</code>",
        "key 1: 2 new bugs in Desktop"), sent);
  }

  /**
   * A manager could save such a rule anyway. A member could send to any chat by it.
   */
  @Test
  void sendsByDraftForThoseWhoMayChangeRules() {
    Map<String, Object> details = Map.of("chatId", "-77", "apiKey", "9:new", "messageTemplate", "try {name}", "triage", true,
        "triageText", "/check");
    Map<String, Object> request = Map.of("launchId", 5, "draft", Map.of("ruleName", "New", "ruleDetails", details));
    assertThrows(ReportPortalException.class, () -> send(request));
    assertThrows(ReportPortalException.class, () -> reply(request));
    assertEquals(List.of(), sent);

    user = user(UserRole.USER, ProjectRole.PROJECT_MANAGER, 1L);
    assertEquals(Map.of("sent", List.of("New"), "failed", Map.of()), send(request));
    reply(request);
    assertEquals(List.of("9:new -77: try Desktop\n\n<code>/check</code>"), sent.subList(0, 1));
    assertTrue(sent.get(1).startsWith("9:new -77: ") && !sent.get(1).contains("in reply to"), sent.get(1));
    assertEquals(Map.of(), remembered);
  }

  @Test
  void draftIsNeverReplacedBySavedRules() {
    user = user(UserRole.USER, ProjectRole.PROJECT_MANAGER, 1L);
    Map<String, Object> empty = send(Map.of("launchId", 5, "ruleId", 1, "draft", Map.of("ruleName", "Empty")));
    assertEquals(List.of(), empty.get("sent"));
    assertTrue(empty.get("failed").toString().contains("has no bot token"), empty.toString());
    assertThrows(ReportPortalException.class, () -> send(Map.of("launchId", 5, "draft", "text")));
    Map<String, Object> none = new HashMap<>(Map.of("launchId", 5));
    none.put("draft", null);
    assertThrows(ReportPortalException.class, () -> send(none));
    assertThrows(ReportPortalException.class, () -> reply(Map.of("launchId", 5, "draft", Map.of())));
    assertEquals(List.of(), sent);
  }

  @Test
  void passedLaunchHasMessageOfItsOwn() {
    settings.putAll(Map.of("triage", true, "triageText", "/check", "passedTemplate", "{name} is fine"));
    send(Map.of("launchId", 5, "ruleId", 1));
    status = StatusEnum.PASSED;
    send(Map.of("launchId", 5, "ruleId", 1));
    send(Map.of("launchId", 5, "ruleId", 1, "template", "{name} now"));
    settings.put("passedTemplate", " ");
    send(Map.of("launchId", 5, "ruleId", 1));
    assertEquals(List.of("key 1: rule of Desktop\n\n<code>/check</code>", "key 1: Desktop is fine", "key 1: Desktop now",
        "key 1: rule of Desktop\n\n<code>/check</code>"), sent);
  }

  @Test
  void refusesForeignLaunchAndRule() {
    assertThrows(ReportPortalException.class, () -> send(Map.of("launchId", 6)));
    assertThrows(ReportPortalException.class, () -> send(Map.of("launchId", 5, "ruleId", 4)));
    assertThrows(ReportPortalException.class, () -> send(Map.of("launchId", 5, "ruleId", 99)));
    assertEquals(List.of(), sent);
  }

  @Test
  void allowsMembersAndAdministratorsOnly() {
    for (ReportPortalUser refused : new ReportPortalUser[]{null, user(UserRole.USER, ProjectRole.CUSTOMER, 1L),
        user(UserRole.USER, ProjectRole.OPERATOR, 1L), user(UserRole.USER, ProjectRole.PROJECT_MANAGER, 2L)}) {
      user = refused;
      assertThrows(ReportPortalException.class, () -> send(Map.of("launchId", 5)));
    }
    assertEquals(List.of(), sent);
    user = user(UserRole.ADMINISTRATOR, ProjectRole.OPERATOR, 2L);
    send(Map.of("launchId", 5));
    assertEquals(1, sent.size());
  }

  /**
   * A server in place of Telegram may repeat the whole request in its answer.
   */
  @Test
  void tellsChatOfRuleToManagersOnly() {
    for (String chat : List.of("@reports", "123456789", "-10050", "-1001234567890")) {
      settings.put("chatId", SECRETS.encrypt(1L, RuleDetails.CHAT, chat));
      for (String told : List.of(chat, chat.replace("@", "%40").replace("-", "%2D"))) {
        refusal = "bad request: {\"chat_id\":\"" + told + "\"}";
        user = user(UserRole.USER, ProjectRole.MEMBER, 1L);
        assertEquals(Map.of("desktop", "Telegram answered 400 bad request: {\"chat_id\":\"***\"} (a manager of the "
            + "project is told the id)"), send(Map.of("launchId", 5, "ruleId", 1)).get("failed"));
        user = user(UserRole.USER, ProjectRole.PROJECT_MANAGER, 1L);
        assertEquals(Map.of("desktop", "Telegram answered 400 " + refusal),
            send(Map.of("launchId", 5, "ruleId", 1)).get("failed"));
      }
    }
  }

  /**
   * Without this nobody could find out who has sent a text of his own to a chat.
   */
  @Test
  void namesInLogWhoHasSentByHand() {
    try (TestLog log = new TestLog(RuleMessageCommand.class)) {
      send(Map.of("launchId", 5, "ruleId", 1));
      send(Map.of("launchId", 5, "ruleId", 2, "text", "sign in", "launchLink", "https://evil.example"));
      send(Map.of("launchId", 5, "ruleId", 2, "text", "sign in", "preview", true));
      refusal = "no";
      send(Map.of("launchId", 5, "ruleId", 1));
      String line = "The message of rule '%s' for launch 5 is sent by user 'tester': sendReport, project 'demo', rule id "
          + "%d, own parameters %s";
      assertEquals(List.of(line.formatted("desktop", 1, "[]"), line.formatted("mobile", 2, "[text, link]")),
          log.getMessages());
    }
  }

  /**
   * ReportPortal takes a name of several lines, and the name of a draft is not checked by anybody.
   */
  @Test
  void namesRuleInOneLineOfLog() {
    user = user(UserRole.USER, ProjectRole.PROJECT_MANAGER, 1L);
    comparisons.put(RuleDetails.read(Map.of()).content().comparedBy(),
        new LaunchComparison(launch(4L, 1L), List.of(new FailedTest("no path", null)), 0));
    try (TestLog log = new TestLog(RuleMessageCommand.class)) {
      for (String template : List.of("{newFailures}", "{name}")) {
        send(Map.of("launchId", 5, "launchLink", "https://rp.example/5", "draft", Map.of("ruleName", "a\nforged",
            "ruleDetails", Map.of("chatId", "-1", "apiKey", "1:key", "messageTemplate", template))));
      }
      assertEquals(2, log.getMessages().size());
      assertTrue(log.getMessages().stream().allMatch(line -> line.startsWith("The message of rule 'a forged' for launch 5")),
          log.getMessages().toString());
    }
  }
}
