package com.epam.reportportal.extension.telegram.sender;

import com.epam.reportportal.extension.telegram.launch.FinishedLaunch;
import com.epam.reportportal.extension.telegram.rule.BotToken;
import com.epam.reportportal.extension.telegram.rule.RuleDetails;
import com.epam.reportportal.extension.telegram.rule.RuleSecrets;
import com.epam.reportportal.extension.telegram.rule.RuleSecrets.UnreadableException;
import com.epam.reportportal.extension.telegram.rule.RuleSettings;
import com.epam.reportportal.extension.telegram.rule.RuleSettings.Address;
import com.epam.reportportal.extension.telegram.rule.TelegramRule;
import java.util.ArrayList;
import java.util.List;

/**
 * Decrypts the chat and the bot token of a rule: to send a message there, or to show the chat to a user.
 */
public class RuleAddresses {

  private final RuleSecrets secrets;

  /**
   * The decrypted chat of a rule.
   *
   * @param chat     empty when the rule has no chat or it cannot be decrypted
   * @param problems why the rule cannot send, including the problems of the token
   */
  public record ReadChat(String chat, List<String> problems) {

    @Override
    public String toString() {
      return "ReadChat[hidden]";
    }
  }

  public RuleAddresses(RuleSecrets secrets) {
    this.secrets = secrets;
  }

  /**
   * Makes a message to send: the text with the chat, the token and the options the rule has now.
   *
   * @throws UnreadableException when the chat or the token cannot be decrypted
   */
  public TelegramMessage address(TelegramRule rule, FinishedLaunch launch, String text) {
    RuleSettings settings = rule.getSettings();
    return new TelegramMessage(launch, rule.getId(), rule.getName(),
        settings.withAddress(secrets.decrypt(launch.projectId(), settings.address())), text);
  }

  public ReadChat readChat(TelegramRule rule, Long projectId) {
    Address address = rule.getSettings().address();
    List<String> problems = new ArrayList<>(address.findGaps());
    String token = read(projectId, RuleDetails.TOKEN, address.token(), problems);
    if (!token.isEmpty() && !BotToken.isRight(token)) {
      problems.add(BotToken.MISTAKE);
    }
    return new ReadChat(read(projectId, RuleDetails.CHAT, address.chat(), problems), problems);
  }

  private String read(Long projectId, String field, String saved, List<String> problems) {
    try {
      return secrets.decrypt(projectId, field, saved);
    } catch (UnreadableException e) {
      problems.add(e.getMessage());
      return "";
    }
  }
}
