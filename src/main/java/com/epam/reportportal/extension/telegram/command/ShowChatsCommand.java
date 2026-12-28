package com.epam.reportportal.extension.telegram.command;

import com.epam.reportportal.extension.CommonPluginCommand;
import com.epam.reportportal.extension.telegram.rule.RuleSecrets;
import com.epam.reportportal.extension.telegram.rule.RuleSecrets.UnreadableException;
import com.epam.ta.reportportal.commons.ReportPortalUser;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Shows the chats of the rules to those who may change them. A saved bot token is shown to nobody.
 */
public class ShowChatsCommand implements CommonPluginCommand<Map<String, Object>> {

  public static final String NAME = "showChats";

  private final Supplier<RuleSecrets> secrets;
  private final Supplier<ReportPortalUser> currentUser;

  public ShowChatsCommand(Supplier<RuleSecrets> secrets, Supplier<ReportPortalUser> currentUser) {
    this.secrets = secrets;
    this.currentUser = currentUser;
  }

  @Override
  public String getName() {
    return NAME;
  }

  /**
   * @param params {@code chatIds} - the chats as the rules have them; the project is put by ReportPortal
   * @return {@code chats} - what they are, by the same values; one that cannot be read is empty
   */
  @Override
  public Map<String, Object> executeCommand(Map<String, Object> params) {
    Long projectId = (Long) params.get("projectId");
    Rights.checkMayChangeRules(currentUser.get(), projectId);
    Map<String, String> chats = new HashMap<>();
    if (params.get("chatIds") instanceof List<?> saved) {
      saved.stream().map(String::valueOf).forEach(chat -> chats.put(chat, read(projectId, chat)));
    }
    return Map.of("chats", chats);
  }

  private String read(Long projectId, String chat) {
    try {
      return secrets.get().show(projectId, RuleSecrets.CHAT, chat);
    } catch (UnreadableException e) {
      return "";
    }
  }
}
