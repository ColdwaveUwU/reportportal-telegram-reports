package com.epam.reportportal.extension.telegram.command;

import com.epam.reportportal.extension.telegram.utils.HiddenText;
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
   * Every chat of Telegram is longer. A shorter text could be a part of usual words and numbers.
   */
  private static final int SHORTEST_CHAT = 5;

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
   * Hides the chat and the new id of a group from the users who cannot see it in the rule. Telegram does not repeat the
   * chat, but another server in its place may repeat the whole request.
   *
   * @param reason why a message is not sent
   * @param chat   the decrypted chat of the message
   */
  String hideIn(String reason, String chat) {
    if (isAllowed) {
      return reason;
    }
    String hidden = chat.length() < SHORTEST_CHAT ? reason : HiddenText.hide(reason, chat);
    String told = GROUP.matcher(hidden).replaceAll("***");
    return told.equals(reason) ? reason : told + " (a manager of the project is told the id)";
  }
}
