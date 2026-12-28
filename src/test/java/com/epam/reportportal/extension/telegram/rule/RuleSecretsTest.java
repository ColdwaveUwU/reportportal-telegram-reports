package com.epam.reportportal.extension.telegram.rule;

import static com.epam.reportportal.extension.telegram.TestSecrets.SECRETS;
import static com.epam.reportportal.extension.telegram.rule.RuleSecrets.CHAT;
import static com.epam.reportportal.extension.telegram.rule.RuleSecrets.TOKEN;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.TestSecrets;
import com.epam.reportportal.extension.telegram.rule.RuleSecrets.UnreadableException;
import java.util.Arrays;
import java.util.Base64;
import java.util.Map;
import org.apache.commons.lang3.ArrayUtils;
import org.junit.jupiter.api.Test;

class RuleSecretsTest {

  private static final String KEY = "123456:secret";

  @Test
  void hidesAndShowsWhatWasTyped() {
    String hidden = SECRETS.hide(1L, TOKEN, " " + KEY + "\n");
    assertTrue(hidden.startsWith("enc:"), hidden);
    assertFalse(hidden.contains("secret"), hidden);
    assertEquals(KEY, SECRETS.show(1L, TOKEN, hidden));
    assertEquals("@reports", SECRETS.show(1L, CHAT, SECRETS.hide(1L, CHAT, "@reports")));
    assertNotEquals(hidden, SECRETS.hide(1L, TOKEN, KEY), "two rules of one bot are not to be told by it");
  }

  @Test
  void leavesWhatIsHiddenEmptyOrPlain() {
    String hidden = SECRETS.hide(1L, TOKEN, KEY);
    assertEquals(hidden, SECRETS.hide(1L, TOKEN, hidden));
    assertEquals(hidden, SECRETS.hide(1L, TOKEN, " " + hidden));
    assertEquals("", SECRETS.hide(1L, TOKEN, " "));
    assertEquals("", SECRETS.show(1L, TOKEN, ""));
    assertEquals(KEY, SECRETS.show(1L, TOKEN, KEY));
  }

  /**
   * A token in the place of a chat would be shown to a manager, and one of another project would send for a stranger.
   */
  @Test
  void isReadOnlyInItsPlace() {
    String hidden = SECRETS.hide(1L, TOKEN, KEY);
    assertThrows(UnreadableException.class, () -> SECRETS.show(1L, CHAT, hidden));
    assertThrows(UnreadableException.class, () -> SECRETS.hide(1L, CHAT, hidden));
    assertThrows(UnreadableException.class, () -> SECRETS.show(11L, TOKEN, hidden));
    assertThrows(UnreadableException.class, () -> SECRETS.show(1L, TOKEN, "enc:"));
    assertThrows(UnreadableException.class, () -> SECRETS.show(1L, TOKEN, "enc:not at all"));
    UnreadableException reason = assertThrows(UnreadableException.class,
        () -> new RuleSecrets(TestSecrets.createEncryptor("another key")).show(1L, TOKEN, hidden));
    assertEquals("The bot token of the rule cannot be read: enter it again in Project Settings - Telegram",
        reason.getMessage());
  }

  /**
   * If only some of the changed values were refused, the token could be found out by them.
   */
  @Test
  void refusesEveryChangedValue() {
    byte[] hidden = Base64.getDecoder().decode(SECRETS.hide(1L, TOKEN, KEY).substring("enc:".length()));
    for (int index = 0; index < hidden.length; index++) {
      byte[] changed = hidden.clone();
      changed[index] ^= 1;
      assertRefused(changed);
      assertRefused(Arrays.copyOf(hidden, index));
      assertRefused(Arrays.copyOfRange(hidden, index + 1, hidden.length));
    }
    assertRefused(ArrayUtils.addAll(hidden, hidden));
  }

  private static void assertRefused(byte[] changed) {
    String value = "enc:" + Base64.getEncoder().encodeToString(changed);
    assertThrows(UnreadableException.class, () -> SECRETS.show(1L, TOKEN, value));
  }

  /**
   * Another key or another form of the values would make the saved rules unreadable.
   */
  @Test
  void readsWhatWasSavedByAnotherServer() {
    String saved = "enc:9l6nA6ymv4M056OODJ0LJPgpcA9G4AnGlBhtZpGXUGSPJ8JyehZUiOYMSsoQCYtVOHbNdG+k";
    assertEquals(KEY, new RuleSecrets(TestSecrets.createEncryptor("the key of ReportPortal")).show(1L, TOKEN, saved));
  }

  /**
   * The guide explains the answer about the token, and the form shows itself that there is no chat.
   */
  @Test
  void namesTokenFirstWhenNeitherCanBeRead() {
    RuleSettings settings = RuleSettings.of(Map.of("chatId", SECRETS.hide(2L, CHAT, "-100"), "apiKey",
        SECRETS.hide(2L, TOKEN, KEY)));
    assertTrue(assertThrows(UnreadableException.class, () -> SECRETS.show(1L, settings)).getMessage().contains("bot token"));
  }

  @Test
  void showsSettingsToSendBy() {
    RuleSettings settings = SECRETS.show(1L, RuleSettings.of(Map.of("chatId", SECRETS.hide(1L, CHAT, "-100"), "apiKey",
        SECRETS.hide(1L, TOKEN, KEY), "messageTemplate", "x", "telegramOptions", Map.of("a", 1))));
    assertEquals(RuleSettings.of(Map.of("chatId", "-100", "apiKey", KEY, "messageTemplate", "x", "telegramOptions",
        Map.of("a", 1))), settings);
  }
}
