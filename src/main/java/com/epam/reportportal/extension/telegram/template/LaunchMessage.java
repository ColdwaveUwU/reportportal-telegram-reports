package com.epam.reportportal.extension.telegram.template;

import java.util.List;

/**
 * The message of a launch built by a template.
 *
 * @param text     Telegram HTML
 * @param problems why the message is not good to send: what Telegram would refuse, and what of the template is not
 *                 understood
 * @param notes    what of the message is shortened, and why there is no comparison with the previous launch; the latter
 *                 appears as soon as a value of it is asked for
 * @param values   the values the template could show
 */
public record LaunchMessage(String text, List<String> problems, List<String> notes, LaunchValues values) {

}
