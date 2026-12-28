package com.epam.reportportal.extension.telegram.command;

import static com.epam.reportportal.extension.telegram.TestSecrets.SECRETS;
import static com.epam.reportportal.extension.telegram.rule.RuleSecrets.CHAT;
import static com.epam.reportportal.extension.telegram.rule.RuleSecrets.TOKEN;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.epam.reportportal.rules.exception.ReportPortalException;
import com.epam.ta.reportportal.commons.ReportPortalUser;
import com.epam.ta.reportportal.entity.project.ProjectRole;
import com.epam.ta.reportportal.entity.user.UserRole;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SecretsCommandsTest {

  private ReportPortalUser user = user(UserRole.USER, ProjectRole.PROJECT_MANAGER, 1L);

  @Test
  void hidesTokenAndChatForProject() {
    Map<String, Object> hidden = hide(Map.of("apiKey", "1:key", "chatId", -100));
    assertEquals(Set.of("apiKey", "chatId"), hidden.keySet());
    assertEquals("1:key", SECRETS.show(1L, TOKEN, (String) hidden.get("apiKey")));
    assertEquals("-100", SECRETS.show(1L, CHAT, (String) hidden.get("chatId")));
    assertEquals(hidden, hide(hidden));
    assertEquals(Map.of("chatId", ""), hide(Map.of("chatId", "")));
  }

  @Test
  void doesNotTakeTokenOfAnotherProject() {
    String foreign = SECRETS.hide(2L, TOKEN, "1:key");
    assertThrows(ReportPortalException.class, () -> hide(Map.of("apiKey", foreign)));
  }

  @Test
  void showsChatsAndNeverTokens() {
    String chat = SECRETS.hide(1L, CHAT, "@reports");
    String token = SECRETS.hide(1L, TOKEN, "1:key");
    String foreign = SECRETS.hide(2L, CHAT, "-100");
    assertEquals(Map.of("chats", Map.of(chat, "@reports", "-5", "-5", token, "", foreign, "")),
        show(List.of(chat, "-5", token, foreign)));
    assertEquals(Map.of("chats", Map.of()), show(null));
  }

  @Test
  void workForThoseWhoMayChangeRules() {
    for (ReportPortalUser refused : new ReportPortalUser[]{null, user(UserRole.USER, ProjectRole.MEMBER, 1L),
        user(UserRole.USER, ProjectRole.OPERATOR, 1L), user(UserRole.USER, ProjectRole.PROJECT_MANAGER, 2L)}) {
      user = refused;
      assertThrows(ReportPortalException.class, () -> hide(Map.of("apiKey", "1:key")));
      assertThrows(ReportPortalException.class, () -> show(List.of("-5")));
    }
    user = user(UserRole.ADMINISTRATOR, ProjectRole.OPERATOR, 2L);
    assertEquals(Map.of("chats", Map.of("-5", "-5")), show(List.of("-5")));
  }

  private Map<String, Object> hide(Map<String, Object> given) {
    Map<String, Object> params = new HashMap<>(given);
    params.put("projectId", 1L);
    return new HideSecretsCommand(() -> SECRETS, () -> user).executeCommand(params);
  }

  private Map<String, Object> show(List<String> chats) {
    Map<String, Object> params = new HashMap<>();
    params.put("chatIds", chats);
    params.put("projectId", 1L);
    return new ShowChatsCommand(() -> SECRETS, () -> user).executeCommand(params);
  }

  private static ReportPortalUser user(UserRole role, ProjectRole projectRole, Long projectId) {
    return ReportPortalUser.userBuilder().withUserName("tester").withPassword("").withAuthorities(Set.of())
        .withUserId(1L).withActive(true).withUserRole(role).withEmail("tester@example.com")
        .withProjectDetails(Map.of("p", new ReportPortalUser.ProjectDetails(projectId, "p", projectRole))).build();
  }
}
