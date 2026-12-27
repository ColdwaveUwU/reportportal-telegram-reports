package com.epam.reportportal.extension.telegram.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.binary.MessageTemplateStore;
import com.epam.reportportal.extension.telegram.event.launch.resolver.AttachmentResolver;
import com.epam.reportportal.extension.telegram.event.launch.resolver.SenderCaseMatcher;
import com.epam.reportportal.extension.telegram.factory.PropertyCollectorFactory;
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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestTemplate;

class SendReportCommandTest {

  private final List<String> sent = new ArrayList<>();
  private ReportPortalUser user = user(UserRole.USER, ProjectRole.MEMBER, 1L);

  @Test
  void sendsToEveryRuleTheLaunchFitsWhateverItsCondition() {
    Map<String, Object> result = send(Map.of("launchId", 5));

    assertEquals(List.of("desktop"), result.get("sent"));
    assertEquals(Map.of("wrong chat", "the chat id is not a number"), result.get("failed"));
    assertEquals(List.of("key 1: rule of Desktop"), sent);
  }

  @Test
  void sendsGivenTextToChosenRule() {
    assertEquals(List.of("mobile"),
        send(Map.of("launchId", "5", "ruleId", 2, "text", "<b>Reviewed</b> ${LAUNCH_NAME}")).get("sent"));
    assertEquals(List.of("key 2: <b>Reviewed</b> Desktop"), sent);
  }

  @Test
  void previewNamesChatsAndSendsNothing() {
    assertEquals(Map.of("messages", List.of(
            Map.of("rule", "desktop", "chat", "1", "message", "rule of Desktop", "problems", List.of()),
            Map.of("rule", "wrong chat", "chat", "@channel", "message", "rule of Desktop", "problems", List.of()))),
        send(Map.of("launchId", 5, "preview", true)));
    assertEquals(List.of(), sent);
  }

  @Test
  void refusesTextTelegramWouldRefuse() {
    ReportPortalException error = assertThrows(ReportPortalException.class,
        () -> send(Map.of("launchId", 5, "text", "<b>x ${TYPO}")));

    assertTrue(error.getMessage().contains("<b> is not closed; unknown name TYPO"), error.getMessage());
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

  private Map<String, Object> send(Map<String, Object> request) {
    Project project = new Project(1L, "docsserver");
    SenderCase email = rule(4, "email", "4", Set.of(), true);
    email.setType("email");
    project.setSenderCases(new LinkedHashSet<>(List.of(rule(1, "desktop", "1", Set.of("Desktop"), true),
        rule(2, "mobile", "2", Set.of("Mobile"), true), rule(3, "off", "3", Set.of(), false), email,
        rule(5, "wrong chat", "@channel", Set.of(), true))));
    AttachmentResolver resolver = new AttachmentResolver(new MessageTemplateStore("src/main/resources"),
        new PropertyCollectorFactory(), id -> Optional.empty());
    TelegramSender sender = new TelegramSender(resolver, new RestTemplate()) {
      @Override
      public void sendMessage(String apiKey, Long chatId, String message) {
        sent.add(apiKey + " " + chatId + ": " + message);
      }
    };
    Map<String, Object> params = new HashMap<>(request);
    params.put("projectId", 1L);
    params.put("projectName", "docsserver");
    return new SendReportCommand(() -> repository(ProjectRepository.class, Map.of(1L, project)),
        () -> repository(LaunchRepository.class, Map.of(5L, launch(5L, 1L), 6L, launch(6L, 2L))),
        () -> new SenderCaseMatcher(null), () -> resolver, () -> sender, () -> user).executeCommand(params);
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
        Map.of("chatId", chatId, "apiKey", "key", "messageTemplate", "rule of ${LAUNCH_NAME}"))));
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
