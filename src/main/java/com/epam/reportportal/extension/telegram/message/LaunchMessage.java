package com.epam.reportportal.extension.telegram.message;

import com.epam.reportportal.extension.telegram.condition.Condition;
import com.epam.reportportal.extension.telegram.launch.ValueWriter;
import com.epam.reportportal.extension.telegram.template.MistakeException;
import com.epam.reportportal.extension.telegram.template.TelegramHtml;
import java.util.List;
import java.util.Optional;

/**
 * A message about a launch, built by a template.
 *
 * @param text     Telegram HTML
 * @param problems why the message must not be sent: Telegram would refuse it, or the template has a mistake
 * @param notes    what was shortened and why there is no comparison; a condition may add a note later
 * @param writer   has all the values of the launch, for a condition and for the settings page
 */
public record LaunchMessage(String text, List<String> problems, Notes notes, ValueWriter writer) {

  /**
   * The result of checking a condition.
   *
   * @param isMet   false when the condition has a mistake
   * @param mistake explains the mistake to the author of the condition
   */
  public record Verdict(boolean isMet, Optional<String> mistake) {

  }

  /**
   * Checks whether the launch meets a condition.
   */
  public Verdict check(String condition) {
    try {
      return new Verdict(Condition.parse(condition).isMet(writer.getValues()), Optional.empty());
    } catch (MistakeException e) {
      return new Verdict(false, Optional.of(e.getMessage()));
    }
  }

  /**
   * Tells whether the message has no text. Telegram refuses a message that has only tags.
   */
  public boolean isEmpty() {
    return TelegramHtml.isEmpty(text);
  }
}
