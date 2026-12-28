package com.epam.reportportal.extension.telegram.command;

import static com.epam.reportportal.rules.exception.ErrorType.BAD_REQUEST_ERROR;

import com.epam.reportportal.extension.CommonPluginCommand;
import com.epam.reportportal.extension.telegram.rule.RuleSecrets;
import com.epam.reportportal.extension.telegram.rule.RuleSecrets.UnreadableException;
import com.epam.reportportal.rules.exception.ReportPortalException;
import com.epam.ta.reportportal.commons.ReportPortalUser;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Encrypts the bot token and the chat for a rule that is about to be saved: ReportPortal saves rules itself, as they come.
 */
public class HideSecretsCommand implements CommonPluginCommand<Map<String, Object>> {

  public static final String NAME = "hideSecrets";

  private final Supplier<RuleSecrets> secrets;
  private final Supplier<ReportPortalUser> currentUser;

  public HideSecretsCommand(Supplier<RuleSecrets> secrets, Supplier<ReportPortalUser> currentUser) {
    this.secrets = secrets;
    this.currentUser = currentUser;
  }

  @Override
  public String getName() {
    return NAME;
  }

  /**
   * @param params {@code apiKey} and {@code chatId} as they are typed, or encrypted as they are saved; the project is put by
   *               ReportPortal
   * @return the same fields to save in the rule
   */
  @Override
  public Map<String, Object> executeCommand(Map<String, Object> params) {
    Long projectId = (Long) params.get("projectId");
    Rights.checkMayChangeRules(currentUser.get(), projectId);
    Map<String, Object> hidden = new HashMap<>();
    try {
      for (String field : List.of(RuleSecrets.TOKEN, RuleSecrets.CHAT)) {
        if (params.get(field) != null) {
          hidden.put(field, secrets.get().hide(projectId, field, String.valueOf(params.get(field))));
        }
      }
    } catch (UnreadableException e) {
      throw new ReportPortalException(BAD_REQUEST_ERROR, e.getMessage());
    }
    return hidden;
  }
}
