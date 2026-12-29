package com.epam.reportportal.extension.telegram.command;

import static com.epam.reportportal.rules.exception.ErrorType.BAD_REQUEST_ERROR;

import com.epam.reportportal.extension.telegram.rule.RuleDetails;
import com.epam.reportportal.extension.telegram.rule.RuleSecrets;
import com.epam.reportportal.extension.telegram.rule.RuleSecrets.UnreadableException;
import com.epam.reportportal.rules.exception.ReportPortalException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Encrypts the bot token and the chat before a rule is saved. ReportPortal saves the rule itself and does not change the
 * values.
 */
public class HideSecretsCommand extends SecretsCommand {

  public static final String NAME = "hideSecrets";

  public HideSecretsCommand(RuleSecrets secrets, Rights rights) {
    super(secrets, rights);
  }

  @Override
  public String getName() {
    return NAME;
  }

  /**
   * @param params {@code apiKey} and {@code chatId}: as the user has typed them, or already encrypted
   * @return the same fields, encrypted
   */
  @Override
  Map<String, Object> execute(CommandParams params) {
    Map<String, Object> encrypted = new HashMap<>();
    try {
      for (String field : List.of(RuleDetails.TOKEN, RuleDetails.CHAT)) {
        params.find(field).ifPresent(value -> encrypted.put(field, secrets.encrypt(params.getProjectId(), field, value)));
      }
    } catch (UnreadableException e) {
      throw new ReportPortalException(BAD_REQUEST_ERROR, e.getMessage());
    }
    return encrypted;
  }
}
