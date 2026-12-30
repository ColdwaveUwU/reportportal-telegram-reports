package com.epam.reportportal.extension.telegram.rule;

import static com.epam.reportportal.extension.telegram.TestSecrets.SECRETS;
import static com.epam.reportportal.extension.telegram.rule.RuleDetails.CHAT;
import static com.epam.reportportal.extension.telegram.rule.RuleDetails.TOKEN;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.TestSecrets;
import com.epam.reportportal.extension.telegram.rule.RuleSecrets.UnreadableException;
import com.epam.reportportal.extension.telegram.rule.RuleSettings.Address;
import java.util.Arrays;
import java.util.Base64;
import org.apache.commons.lang3.ArrayUtils;
import org.junit.jupiter.api.Test;

class RuleSecretsTest {

  private static final String KEY = "123456:secret";
  private static final String MARK_OF_CHAT = "7ec2d7cadd604a2991de6e2349878296acfb3c6ac5f0baeaa65eb62d39af32e9";

  @Test
  void hidesAndShowsWhatWasTyped() {
    String hidden = SECRETS.encrypt(1L, TOKEN, " " + KEY + "\n");
    assertTrue(hidden.startsWith("enc:"), hidden);
    assertFalse(hidden.contains("secret"), hidden);
    assertEquals(KEY, SECRETS.decrypt(1L, TOKEN, hidden));
    assertEquals("@reports", SECRETS.decrypt(1L, CHAT, SECRETS.encrypt(1L, CHAT, "@reports")));
    assertNotEquals(hidden, SECRETS.encrypt(1L, TOKEN, KEY), "two rules of one bot are not to be told by it");
  }

  @Test
  void leavesWhatIsHiddenEmptyOrPlain() {
    String hidden = SECRETS.encrypt(1L, TOKEN, KEY);
    assertEquals(hidden, SECRETS.encrypt(1L, TOKEN, hidden));
    assertEquals(hidden, SECRETS.encrypt(1L, TOKEN, " " + hidden));
    assertEquals("", SECRETS.encrypt(1L, TOKEN, " "));
    assertEquals("", SECRETS.decrypt(1L, TOKEN, ""));
    assertEquals(KEY, SECRETS.decrypt(1L, TOKEN, KEY));
  }

  /**
   * An encrypted token in the chat field would be shown to a manager. A token of another project would send messages by a
   * foreign bot.
   */
  @Test
  void isReadOnlyInItsPlace() {
    String hidden = SECRETS.encrypt(1L, TOKEN, KEY);
    assertThrows(UnreadableException.class, () -> SECRETS.decrypt(1L, CHAT, hidden));
    assertThrows(UnreadableException.class, () -> SECRETS.encrypt(1L, CHAT, hidden));
    assertThrows(UnreadableException.class, () -> SECRETS.decrypt(11L, TOKEN, hidden));
    assertThrows(UnreadableException.class, () -> SECRETS.decrypt(1L, TOKEN, "enc:"));
    assertThrows(UnreadableException.class, () -> SECRETS.decrypt(1L, TOKEN, "enc:not at all"));
    UnreadableException reason = assertThrows(UnreadableException.class,
        () -> new RuleSecrets(TestSecrets.createEncryptor("another key")).decrypt(1L, TOKEN, hidden));
    assertEquals("The bot token of the rule cannot be read: enter it again in Project Settings - Telegram",
        reason.getMessage());
  }

  /**
   * If some changed values were accepted, an attacker could learn the token from the answers.
   */
  @Test
  void refusesEveryChangedValue() {
    byte[] hidden = Base64.getDecoder().decode(SECRETS.encrypt(1L, TOKEN, KEY).substring("enc:".length()));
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
    assertThrows(UnreadableException.class, () -> SECRETS.decrypt(1L, TOKEN, value));
  }

  /**
   * The saved rules must stay readable, so the key and the format must never change.
   */
  @Test
  void readsWhatWasSavedByAnotherServer() {
    String saved = "enc:9l6nA6ymv4M056OODJ0LJPgpcA9G4AnGlBhtZpGXUGSPJ8JyehZUiOYMSsoQCYtVOHbNdG+k";
    assertEquals(KEY, new RuleSecrets(TestSecrets.createEncryptor("the key of ReportPortal")).decrypt(1L, TOKEN, saved));
  }

  /**
   * The guide explains the error about the token, and the form reports a missing chat itself.
   */
  @Test
  void namesTokenFirstWhenNeitherCanBeRead() {
    Address address = new Address(SECRETS.encrypt(2L, CHAT, "-100"), SECRETS.encrypt(2L, TOKEN, KEY));
    assertTrue(assertThrows(UnreadableException.class, () -> SECRETS.decrypt(1L, address)).getMessage()
        .contains("bot token"));
  }

  @Test
  void showsAddressToSendTo() {
    assertEquals(new Address("-100", KEY),
        SECRETS.decrypt(1L, new Address(SECRETS.encrypt(1L, CHAT, "-100"), SECRETS.encrypt(1L, TOKEN, KEY))));
  }

  /**
   * The marks are compared by all the servers and by the next versions, so they must never change.
   */
  @Test
  void marksTextByItsKey() {
    String mark = SECRETS.createMark("1 -100");
    assertEquals(MARK_OF_CHAT, mark);
    assertEquals(mark, new RuleSecrets(TestSecrets.createEncryptor("the key of ReportPortal")).createMark("1 -100"));
    assertNotEquals(mark, SECRETS.createMark("1 -101"));
    assertNotEquals(mark, new RuleSecrets(TestSecrets.createEncryptor("another key")).createMark("1 -100"));
  }
}
