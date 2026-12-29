package com.epam.reportportal.extension.telegram.command;

import com.epam.reportportal.extension.CommonPluginCommand;
import com.epam.reportportal.extension.telegram.rule.RuleSecrets;
import java.util.Map;

/**
 * A command that works with the bot token or the chat of a rule. Only the users who may change the rules can run it.
 */
abstract class SecretsCommand implements CommonPluginCommand<Map<String, Object>> {

  protected final RuleSecrets secrets;
  private final Rights rights;

  SecretsCommand(RuleSecrets secrets, Rights rights) {
    this.secrets = secrets;
    this.rights = rights;
  }

  @Override
  public final Map<String, Object> executeCommand(Map<String, Object> given) {
    CommandParams params = new CommandParams(given);
    rights.checkMayChangeRules(params.getProjectId());
    return execute(params);
  }

  abstract Map<String, Object> execute(CommandParams params);
}
