package com.epam.reportportal.extension.telegram.command;

import com.epam.reportportal.extension.telegram.launch.ReportedLaunch;
import com.epam.reportportal.extension.telegram.rule.TelegramRule;
import java.util.List;

/**
 * What a sending command has to do, read from the database.
 *
 * @param rules    the rules to send by, at least one
 * @param text     sent instead of the message of a rule, may be empty
 * @param template used instead of the template of a rule, may be empty
 */
record MessageRequest(ReportedLaunch reported, List<TelegramRule> rules, String text, String template) {

}
