package com.epam.reportportal.extension.telegram.sender;

import com.epam.reportportal.extension.telegram.launch.FinishedLaunch;
import com.epam.reportportal.extension.telegram.rule.RuleSettings;
import com.epam.reportportal.extension.telegram.utils.LogText;

/**
 * A built message with everything that is needed to send it.
 *
 * @param launch   the launch the message is about
 * @param ruleId   stays the same when a user renames the rule; null for a rule that is not saved
 * @param rule     the name of the rule at the time of building
 * @param settings the settings of the rule with the decrypted address
 * @param text     Telegram HTML
 */
public record TelegramMessage(FinishedLaunch launch, Long ruleId, String rule, RuleSettings settings, String text) {

  /**
   * Used in the log, so it does not contain the settings: they have the bot token.
   */
  @Override
  public String toString() {
    return "rule '" + LogText.toLine(rule) + "' for launch " + launch.id();
  }
}
