package com.epam.reportportal.extension.telegram.command;

import static com.epam.reportportal.extension.telegram.TestSecrets.SECRETS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.comparison.LaunchComparison;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison.FailedTest;
import com.epam.reportportal.extension.telegram.rule.RuleSecrets;
import com.epam.reportportal.extension.telegram.rule.RuleSettings;
import com.epam.reportportal.extension.telegram.rule.SenderCaseMatcher;
import com.epam.reportportal.extension.telegram.sender.MessageBuilder;
import com.epam.reportportal.extension.telegram.sender.SentMessages;
import com.epam.reportportal.extension.telegram.sender.TelegramMessage;
import com.epam.reportportal.extension.telegram.sender.TelegramSender;
import com.epam.reportportal.rules.exception.ReportPortalException;
import com.epam.ta.reportportal.commons.ReportPortalUser;
import com.epam.ta.reportportal.dao.LaunchRepository;
import com.epam.ta.reportportal.dao.ProjectRepository;
import com.epam.ta.reportportal.entity.enums.SendCase;
import com.epam.ta.reportportal.entity.launch.Launch;
import com.epam.ta.reportportal.entity.project.Project;
import com.epam.ta.reportportal.entity.project.ProjectRole;
import com.epam.ta.reportportal.entity.project.email.SenderCase;
import com.epam.ta.reportportal.entity.project.email.SenderCaseOptions;
import com.epam.ta.reportportal.entity.user.UserRole;
import java.lang.reflect.Proxy;
import java.net.ConnectException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

class SendReportCommandTest {

  private final List<String> sent = new ArrayList<>();
  private final Map<List<String>, LaunchComparison> comparisons = new HashMap<>();
  /** Of the first rule, over the usual ones. */
  private final Map<String, Object> settings = new HashMap<>();
  /** The ids of the sent messages by the rules and the launches. */
  private final Map<String, Long> remembered = new HashMap<>();
  private String refusal = "";
  private int refusalStatus = 400;
  private boolean isUnreachable;
  private int tries;
  private int openTransactions;
  private ReportPortalUser user = user(UserRole.USER, ProjectRole.MEMBER, 1L);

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
  void previewNamesChatsToManagersAndSendsNothing() {
    user = user(UserRole.USER, ProjectRole.PROJECT_MANAGER, 1L);

    assertEquals(List.of(
            Map.of("rule", "desktop", "chat", "1", "message", "rule of Desktop", "problems", List.of()),
            Map.of("rule", "nothing to say", "chat", "@channel", "message", "", "problems",
                List.of("the message is empty"))), preview(Map.of("launchId", 5)));
    assertEquals(List.of(), sent);
  }

  /**
   * A tool asks a member to confirm the message by what the preview says: a change of the chat has to be seen in it.
   */
  @Test
  void previewShowsMembersOnlyThatChatIsChanged() {
    settings.put("chatId", SECRETS.hide(1L, RuleSecrets.CHAT, "-100"));
    Object mark = preview(Map.of("launchId", 5, "ruleId", 1)).get(0).get("chat");
    assertTrue(String.valueOf(mark).matches("hidden [0-9a-f]{8}"), String.valueOf(mark));
    assertEquals(mark, preview(Map.of("launchId", 5, "ruleId", 1)).get(0).get("chat"));

    settings.put("chatId", SECRETS.hide(1L, RuleSecrets.CHAT, "-200"));
    assertNotEquals(mark, preview(Map.of("launchId", 5, "ruleId", 1)).get(0).get("chat"));
  }

  /**
   * As a rule added on the Notifications page of ReportPortal is.
   */
  @Test
  void namesWhatRuleLacks() {
    settings.putAll(Map.of("apiKey", "", "chatId", ""));
    String token = "The rule has no bot token: set it in Project Settings - Telegram";
    String chat = "The rule has no chat: set it in Project Settings - Telegram";

    assertEquals(List.of(Map.of("rule", "desktop", "chat", "", "message", "rule of Desktop", "problems",
        List.of(token, chat))), preview(Map.of("launchId", 5, "ruleId", 1)));
    assertEquals(Map.of("desktop", token + "; " + chat), send(Map.of("launchId", 5, "ruleId", 1)).get("failed"));
  }

  @Test
  void saysThatTokenCannotBeRead() {
    settings.put("apiKey", SECRETS.hide(2L, RuleSecrets.TOKEN, "key"));
    String reason = "The bot token of the rule cannot be read: enter it again in Project Settings - Telegram";

    assertEquals(Map.of("sent", List.of(), "failed", Map.of("desktop", reason)),
        send(Map.of("launchId", 5, "ruleId", 1)));
    user = user(UserRole.USER, ProjectRole.PROJECT_MANAGER, 1L);
    assertEquals(List.of(Map.of("rule", "desktop", "chat", "1", "message", "rule of Desktop", "problems",
        List.of(reason))), preview(Map.of("launchId", 5, "ruleId", 1)));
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
    settings.put("messageTemplate", "{description}{newFailures}");
    comparisons.put(RuleSettings.of(Map.of()).comparedBy(),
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
  void repliesToMessageOfRuleWithTriage() {
    settings.putAll(Map.of("triage", true, "triageText", "/check {link}", "triageReply", "done {name}"));
    Map<String, Object> done = Map.of("launchId", 5, "launchLink", "https://rp.example/5", "reply", true);

    assertEquals(Map.of("sent", List.of("desktop"), "failed", Map.of()), send(done));
    send(Map.of("launchId", 5, "launchLink", "https://rp.example/5"));
    send(done);
    send(Map.of("launchId", 5, "ruleId", 1, "reply", true, "text", "<b>2 new bugs</b> in {name}"));

    assertEquals(List.of("key 1: done Desktop", "key 1: rule of Desktop\n\n<code>/check https://rp.example/5</code>",
        "key 1: done Desktop - in reply to 102", "key 1: <b>2 new bugs</b> in Desktop - in reply to 102"), sent);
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

  @Test
  void previewShowsReply() {
    settings.put("triage", true);
    List<Map<String, Object>> messages = preview(Map.of("launchId", 5, "reply", true));
    assertEquals(1, messages.size());
    assertTrue(String.valueOf(messages.get(0).get("message")).startsWith("✅ <b>Triage is done:</b>"), messages.toString());
    assertEquals("done", preview(Map.of("launchId", 5, "reply", true, "text", "done")).get(0).get("message"));
    assertEquals(List.of(), sent);
  }

  @Test
  void repliesOnlyWhereTriageIsOn() {
    settings.put("triageText", "/check");
    Map<String, Map<String, Object>> refusals = Map.of(
        "No enabled Telegram rule of the project with Triage on fits the launch", Map.of("launchId", 5, "reply", true),
        "The project has no Telegram rule 1 with Triage on", Map.of("launchId", 5, "ruleId", 1, "reply", true),
        "The project has no Telegram rule 99", Map.of("launchId", 5, "ruleId", 99));
    refusals.forEach((reason, request) -> {
      String told = assertThrows(ReportPortalException.class, () -> send(request)).getMessage();
      assertTrue(told.contains(reason), told);
    });
    assertEquals(List.of(), sent);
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

  @SuppressWarnings("unchecked")
  private List<Map<String, Object>> preview(Map<String, Object> request) {
    Map<String, Object> params = new HashMap<>(request);
    params.put("preview", true);
    return (List<Map<String, Object>>) send(params).get("messages");
  }

  private Map<String, Object> send(Map<String, Object> request) {
    Project project = new Project(1L, "demo");
    SenderCase email = rule(4, "email", "4", Set.of(), true);
    email.setType("email");
    SenderCase desktop = rule(1, "desktop", "1", Set.of("Desktop"), true);
    desktop.getRuleDetails().getOptions().putAll(settings);
    project.setSenderCases(new LinkedHashSet<>(List.of(desktop,
        rule(2, "mobile", "2", Set.of("Mobile"), true), rule(3, "off", "3", Set.of(), false), email,
        rule(5, "nothing to say", "@channel", Set.of(), true))));
    MessageBuilder builder = new MessageBuilder(Path.of("src/main/resources/message-template/template.txt"),
        (id, attributes) -> Optional.ofNullable(comparisons.get(attributes)), id -> Optional.empty());
    SentMessages messages = new SentMessages(null, null) {
      @Override
      public void remember(TelegramMessage message, long id) {
        remembered.put(message.toString(), id);
      }

      @Override
      public Optional<Long> find(TelegramMessage message) {
        return Optional.ofNullable(remembered.get(message.toString()));
      }
    };
    TelegramSender sender = new TelegramSender(builder, SECRETS, messages, new RestTemplate(), "https://telegram.example") {
      @Override
      public long sendMessage(String apiKey, String chatId, String message, Map<String, Object> options) {
        assertEquals(0, openTransactions, "the database is held while Telegram answers");
        tries++;
        if (isUnreachable) {
          throw new ResourceAccessException("", new ConnectException());
        }
        if (!refusal.isEmpty()) {
          throw HttpClientErrorException.create(HttpStatus.valueOf(refusalStatus), "", new HttpHeaders(), refusal.getBytes(), null);
        }
        sent.add(apiKey + " " + chatId + ": " + message + (options.get("reply_parameters") instanceof Map<?, ?> reply
            ? " - in reply to " + reply.get("message_id") : ""));
        return 100 + sent.size();
      }
    };
    Map<String, Object> params = new HashMap<>(request);
    boolean isReply = params.remove("reply") != null;
    params.put("projectId", 1L);
    params.put("projectName", "demo");
    return new SendReportCommand(() -> repository(ProjectRepository.class, Map.of(1L, project)),
        () -> repository(LaunchRepository.class, Map.of(5L, launch(5L, 1L), 6L, launch(6L, 2L))),
        () -> new SenderCaseMatcher(null), () -> builder, () -> sender, () -> SECRETS, () -> user,
        new TransactionOperations() {
          @Override
          public <T> T execute(TransactionCallback<T> action) {
            openTransactions++;
            try {
              return action.doInTransaction(new SimpleTransactionStatus());
            } finally {
              openTransactions--;
            }
          }
        }, isReply).executeCommand(params);
  }

  @SuppressWarnings("unchecked")
  private static <T> T repository(Class<T> type, Map<Long, ?> found) {
    return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, arguments) ->
        "findById".equals(method.getName()) ? Optional.ofNullable(found.get((Long) arguments[0])) : null);
  }

  private static ReportPortalUser user(UserRole role, ProjectRole projectRole, Long projectId) {
    return ReportPortalUser.userBuilder().withUserName("tester").withPassword("").withAuthorities(Set.of())
        .withUserId(1L).withActive(true).withUserRole(role).withEmail("tester@example.com")
        .withProjectDetails(Map.of("p", new ReportPortalUser.ProjectDetails(projectId, "p", projectRole))).build();
  }

  private static SenderCase rule(long id, String name, String chatId, Set<String> launchNames, boolean enabled) {
    SenderCase rule = new SenderCase();
    rule.setId(id);
    rule.setRuleName(name);
    rule.setType("telegram");
    rule.setEnabled(enabled);
    rule.setSendCase(SendCase.MORE_50);
    rule.setLaunchNames(launchNames);
    rule.setRuleDetails(new SenderCaseOptions(new HashMap<>(
        Map.of("chatId", SECRETS.hide(1L, RuleSecrets.CHAT, chatId), "apiKey", SECRETS.hide(1L, RuleSecrets.TOKEN, "key"),
            "condition", "{passingRate} < 1", "messageTemplate",
            "nothing to say".equals(name) ? "{description}" : "rule of {name}"))));
    return rule;
  }

  private static Launch launch(Long id, Long projectId) {
    Launch launch = new Launch(id);
    launch.setProjectId(projectId);
    launch.setName("Desktop");
    launch.setAttributes(Set.of());
    launch.setStatistics(Set.of());
    return launch;
  }
}
