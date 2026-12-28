package com.epam.reportportal.extension.telegram.sender;

import com.epam.reportportal.extension.telegram.rule.RuleSettings;

/**
 * A message that is built and only has to be sent, without the database.
 *
 * @param rule     the name of the rule, which may be another by the time the message is sent, unlike its id
 * @param settings where to send it and how
 * @param text     Telegram HTML
 */
public record TelegramMessage(Long projectId, Long ruleId, String rule, Long launchId, RuleSettings settings,
                              String text) {

  /**
   * For the log, so without the settings: they hold the token of the bot.
   */
  @Override
  public String toString() {
    return "rule '" + rule + "' for launch " + launchId;
  }
}
