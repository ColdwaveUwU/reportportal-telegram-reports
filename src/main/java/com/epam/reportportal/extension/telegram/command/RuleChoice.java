package com.epam.reportportal.extension.telegram.command;

import com.epam.reportportal.extension.telegram.rule.TelegramRule;
import java.util.function.Predicate;

/**
 * Which rules a command may use.
 *
 * @param description ends the error about missing rules; begins with a space or is empty
 */
record RuleChoice(Predicate<TelegramRule> isWanted, String description) {

  static final RuleChoice ALL = new RuleChoice(rule -> true, "");
  static final RuleChoice WITH_TRIAGE = new RuleChoice(rule -> rule.getSettings().content().triage().isOn(),
      " with Triage on");
}
