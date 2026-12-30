package com.epam.reportportal.extension.telegram.command;

import static com.epam.reportportal.extension.telegram.TestSecrets.SECRETS;
import static com.epam.reportportal.extension.telegram.TestUsers.user;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.rule.RuleDetails;
import com.epam.ta.reportportal.entity.project.ProjectRole;
import com.epam.ta.reportportal.entity.user.UserRole;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import org.apache.commons.codec.digest.DigestUtils;
import org.junit.jupiter.api.Test;

class PreviewOfSendingTest extends SendingFixture {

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
   * A tool shows the preview to a user before sending. The user must see that the chat has changed.
   */
  @Test
  void previewShowsMembersOnlyThatChatIsChanged() {
    settings.put("chatId", SECRETS.encrypt(1L, RuleDetails.CHAT, "-100"));
    Object mark = preview(Map.of("launchId", 5, "ruleId", 1)).get(0).get("chat");
    assertTrue(String.valueOf(mark).matches("hidden [0-9a-f]{8}"), String.valueOf(mark));
    assertEquals(mark, preview(Map.of("launchId", 5, "ruleId", 1)).get(0).get("chat"));

    settings.put("chatId", SECRETS.encrypt(1L, RuleDetails.CHAT, "-200"));
    assertNotEquals(mark, preview(Map.of("launchId", 5, "ruleId", 1)).get(0).get("chat"));
  }

  /**
   * ReportPortal creates such a rule on the Notifications page.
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
    settings.put("apiKey", SECRETS.encrypt(2L, RuleDetails.TOKEN, "key"));
    String reason = "The bot token of the rule cannot be read: enter it again in Project Settings - Telegram";

    assertEquals(Map.of("sent", List.of(), "failed", Map.of("desktop", reason)),
        send(Map.of("launchId", 5, "ruleId", 1)));
    user = user(UserRole.USER, ProjectRole.PROJECT_MANAGER, 1L);
    assertEquals(List.of(Map.of("rule", "desktop", "chat", "1", "message", "rule of Desktop", "problems",
        List.of(reason))), preview(Map.of("launchId", 5, "ruleId", 1)));
  }

  /**
   * A flag may come as a text, like the settings of a rule.
   */
  @Test
  void showsPreviewWhateverTypeItsFlagHas() {
    for (Object on : List.of(true, "true", " true ")) {
      assertTrue(send(Map.of("launchId", 5, "preview", on)).containsKey("messages"), on.toString());
    }
    assertEquals(List.of(), sent);
    assertEquals(List.of("desktop"), send(Map.of("launchId", 5, "preview", "false")).get("sent"));
  }

  /**
   * A hash of the chat itself could be guessed by trying all the numbers.
   */
  @Test
  void marksChatByWhatRuleHas() {
    String saved = SECRETS.encrypt(1L, RuleDetails.CHAT, "-100");
    settings.put("chatId", saved);
    assertEquals("hidden " + DigestUtils.sha256Hex(saved).substring(0, 8),
        preview(Map.of("launchId", 5, "ruleId", 1)).get(0).get("chat"));
  }

  @Test
  void previewShowsReply() {
    settings.put("triage", true);
    List<Map<String, Object>> messages = previewReply(Map.of("launchId", 5));
    assertEquals(1, messages.size());
    assertTrue(String.valueOf(messages.get(0).get("message")).startsWith("✅ <b>Triage is done:</b>"), messages.toString());
    assertEquals("done", previewReply(Map.of("launchId", 5, "text", "done")).get(0).get("message"));
    assertEquals(List.of(), sent);
  }

  private List<Map<String, Object>> preview(Map<String, Object> request) {
    return preview(this::send, request);
  }

  private List<Map<String, Object>> previewReply(Map<String, Object> request) {
    return preview(this::reply, request);
  }

  @SuppressWarnings("unchecked")
  private static List<Map<String, Object>> preview(UnaryOperator<Map<String, Object>> command, Map<String, Object> request) {
    Map<String, Object> params = new HashMap<>(request);
    params.put("preview", true);
    return (List<Map<String, Object>>) command.apply(params).get("messages");
  }

  /**
   * Such a rule was saved through the API by an earlier version, which did not check the token.
   */
  @Test
  void saysThatTokenOfOldRuleIsWrong() {
    settings.put("apiKey", SECRETS.encrypt(1L, RuleDetails.TOKEN, "x/../../internal"));
    String reason = "The bot token is wrong: it has to be a number, a colon and a key of letters, digits, _ and -. "
        + "Copy it again from BotFather";
    assertEquals(List.of(reason), preview(Map.of("launchId", 5, "ruleId", 1)).get(0).get("problems"));
    assertEquals(Map.of("desktop", reason), send(Map.of("launchId", 5, "ruleId", 1)).get("failed"));
    assertEquals(0, tries);
  }
}
