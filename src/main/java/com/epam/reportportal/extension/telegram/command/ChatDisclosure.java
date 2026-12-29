package com.epam.reportportal.extension.telegram.command;

import java.util.regex.Pattern;
import org.apache.commons.codec.digest.DigestUtils;

/**
 * Decides how much a user may learn about the chat of a rule. Only the users who may change the rules see the chat itself.
 *
 * @param isAllowed whether the user may change the rules
 */
record ChatDisclosure(boolean isAllowed) {

  /**
   * The id of a group in an answer of Telegram. When a group is upgraded, the answer contains its new id.
   */
  private static final Pattern GROUP = Pattern.compile("-\\d{5,}");
  private static final int MARK_LENGTH = 8;

  /**
   * Other users see a mark instead of the chat. The mark changes when the chat changes. It is a hash of the encrypted value:
   * a hash of the chat itself could be guessed by trying all the numbers.
   *
   * @param saved the chat as it is saved in the rule, encrypted
   */
  String show(String chat, String saved) {
    if (isAllowed) {
      return chat;
    }
    return saved.isEmpty() ? "" : "hidden " + DigestUtils.sha256Hex(saved).substring(0, MARK_LENGTH);
  }

  /**
   * Hides the new id of a group from the users who cannot put it into the rule.
   *
   * @param reason why a message is not sent
   */
  String hideIn(String reason) {
    String told = isAllowed ? reason : GROUP.matcher(reason).replaceAll("***");
    return told.equals(reason) ? reason : told + " (a manager of the project is told the id)";
  }
}
