package com.epam.reportportal.extension.telegram.command;

import com.epam.reportportal.extension.telegram.rule.RuleDetails;
import com.epam.reportportal.extension.telegram.rule.RuleSecrets;
import com.epam.reportportal.extension.telegram.rule.RuleSecrets.UnreadableException;
import java.util.HashMap;
import java.util.Map;

/**
 * Decrypts the chats of the rules for the users who may change the rules. The plugin never shows a saved bot token.
 */
public class ShowChatsCommand extends SecretsCommand {

  public static final String NAME = "showChats";

  public ShowChatsCommand(RuleSecrets secrets, Rights rights) {
    super(secrets, rights);
  }

  @Override
  public String getName() {
    return NAME;
  }

  /**
   * @param params {@code chatIds} - the chats as they are saved in the rules
   * @return {@code chats} - the decrypted chats by the saved values; empty for a chat that cannot be decrypted
   */
  @Override
  Map<String, Object> execute(CommandParams params) {
    Map<String, String> chats = new HashMap<>();
    params.getChats().forEach(chat -> chats.put(chat, read(params.getProjectId(), chat)));
    return Map.of("chats", chats);
  }

  private String read(Long projectId, String chat) {
    try {
      return secrets.decrypt(projectId, RuleDetails.CHAT, chat);
    } catch (UnreadableException e) {
      return "";
    }
  }
}
