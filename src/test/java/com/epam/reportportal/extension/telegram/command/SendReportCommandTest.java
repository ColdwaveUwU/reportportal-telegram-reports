package com.epam.reportportal.extension.telegram.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.comparison.LaunchComparison;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison.FailedTest;
import com.epam.reportportal.extension.telegram.rule.RuleSettings;
import com.epam.reportportal.extension.telegram.rule.SenderCaseMatcher;
import com.epam.reportportal.extension.telegram.sender.MessageBuilder;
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
  void sendsGivenTextToChosenRule() {
    assertEquals(List.of("mobile"),
        send(Map.of("launchId", "5", "ruleId", 2, "text", "<b>Reviewed</b> {name}")).get("sent"));
    assertEquals(List.of("key 2: <b>Reviewed</b> Desktop"), sent);
  }

  @Test
  void previewNamesChatsAndSendsNothing() {
    assertEquals(Map.of("messages", List.of(
            Map.of("rule", "desktop", "chat", "1", "message", "rule of Desktop", "problems", List.of()),
            Map.of("rule", "nothing to say", "chat", "@channel", "message", "", "problems",
                List.of("the message is empty")))),
        send(Map.of("launchId", 5, "preview", true)));
    assertEquals(List.of(), sent);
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
    TelegramSender sender = new TelegramSender(builder, new RestTemplate(), "https://telegram.example") {
      @Override
      public void sendMessage(String apiKey, String chatId, String message, Map<String, Object> options) {
        assertEquals(0, openTransactions, "the database is held while Telegram answers");
        tries++;
        if (isUnreachable) {
          throw new ResourceAccessException("", new ConnectException());
        }
        if (!refusal.isEmpty()) {
          throw HttpClientErrorException.create(HttpStatus.valueOf(refusalStatus), "", new HttpHeaders(), refusal.getBytes(), null);
        }
        sent.add(apiKey + " " + chatId + ": " + message);
      }
    };
    Map<String, Object> params = new HashMap<>(request);
    params.put("projectId", 1L);
    params.put("projectName", "demo");
    return new SendReportCommand(() -> repository(ProjectRepository.class, Map.of(1L, project)),
        () -> repository(LaunchRepository.class, Map.of(5L, launch(5L, 1L), 6L, launch(6L, 2L))),
        () -> new SenderCaseMatcher(null), () -> builder, () -> sender, () -> user,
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
        }).executeCommand(params);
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
        Map.of("chatId", chatId, "apiKey", "key", "condition", "{passingRate} < 1", "messageTemplate",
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
