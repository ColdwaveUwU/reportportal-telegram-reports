package com.epam.reportportal.extension.telegram.rule;

import com.epam.reportportal.extension.telegram.template.MessageStyle;
import com.epam.ta.reportportal.entity.enums.StatusEnum;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.apache.commons.lang3.StringUtils;

/**
 * The settings of a rule that only this plugin uses. {@link RuleDetails} reads them.
 *
 * @param address    where to send
 * @param autoReport when to send automatically
 * @param content    what to send
 * @param options    additional fields for the {@code sendMessage} method of Telegram
 */
public record RuleSettings(Address address, AutoReport autoReport, Content content, Map<String, Object> options) {

  public RuleSettings withAddress(Address another) {
    return new RuleSettings(another, autoReport, content, options);
  }

  /**
   * The chat and the bot of a rule. Both values are encrypted in a saved rule, see {@link RuleSecrets}.
   *
   * @param chat  the id of a chat or {@code @channel}
   * @param token the token of the bot
   */
  public record Address(String chat, String token) {

    private static final String GAP = "The rule has no %s: set it in Project Settings - Telegram";

    /**
     * Call it for a decrypted address.
     *
     * @return the bot and the chat: they stay the same when the bot gets a new token
     */
    public String getPlace() {
      return BotToken.getId(token) + " " + chat;
    }

    /**
     * @return what is missing to send a message; empty when nothing is missing
     */
    public List<String> findGaps() {
      List<String> gaps = new ArrayList<>();
      if (token.isEmpty()) {
        gaps.add(GAP.formatted("bot token"));
      }
      if (chat.isEmpty()) {
        gaps.add(GAP.formatted("chat"));
      }
      return gaps;
    }

    /**
     * An address may be decrypted, so its text must not get into a log or an error.
     */
    @Override
    public String toString() {
      return "Address[hidden]";
    }
  }

  /**
   * When a rule sends automatically.
   *
   * @param isOn      whether it does; a user can send by any rule by hand
   * @param condition a text for {@code Condition}. Without it the plugin uses the "In case" setting of ReportPortal, see
   *                  {@link SendCases}
   */
  public record AutoReport(boolean isOn, String condition) {

  }

  /**
   * What the messages of a rule say.
   *
   * @param template       empty for the default one
   * @param passedTemplate the template for launches that have passed, empty when they have the same message as the others
   * @param comparedBy     the attributes that must have the same values in the previous launch. An attribute with
   *                       {@code ?} is only preferred. Without attributes the launches are compared by name
   * @param style          how to write the values
   * @param triage         additions for the people who investigate the failures
   */
  public record Content(String template, String passedTemplate, List<String> comparedBy, MessageStyle style,
      Triage triage) {

    /**
     * Much more than a rule needs. The database looks at every earlier launch for each of the attributes.
     */
    private static final int MOST_COMPARED = 20;

    /**
     * @return the attributes that are used: the first ones when there are too many
     */
    public List<String> chooseCompared() {
      return comparedBy.stream().limit(MOST_COMPARED).toList();
    }

    /**
     * @return explanations of the wrong settings
     */
    public List<String> findProblems() {
      return comparedBy.size() <= MOST_COMPARED ? style.problems() : Stream.concat(style.problems().stream(), Stream.of(
          "the launches are compared by at most " + MOST_COMPARED + " attributes, not " + comparedBy.size())).toList();
    }

    /**
     * Chooses the template by the result of a launch. A message of its own about a passed launch has no text for copying:
     * there is nothing to investigate.
     *
     * @param status may be null when there is no launch
     */
    public Content chooseFor(StatusEnum status) {
      return status == StatusEnum.PASSED && !StringUtils.isBlank(passedTemplate) ? withWholeText(passedTemplate) : this;
    }

    /**
     * @param another a new template for any launch; a blank one is ignored
     */
    public Content withTemplate(String another) {
      return StringUtils.isBlank(another) ? this
          : new Content(another, StringUtils.isBlank(passedTemplate) ? "" : another, comparedBy, style, triage);
    }

    /**
     * Uses the text as the whole message. The triage is switched off, so no text for copying is added.
     */
    public Content withWholeText(String text) {
      return new Content(text, "", comparedBy, style, Triage.OFF);
    }
  }

  /**
   * Support for the triage: people investigate the failures after the message comes, and a reply to the message tells that
   * they have finished.
   *
   * @param isOn  when false, the texts are empty
   * @param text  added to the end of the message for copying, such as a command; may be empty
   * @param reply the template of the reply, empty for the default one
   */
  public record Triage(boolean isOn, String text, String reply) {

    static final Triage OFF = new Triage(false, "", "");
  }
}
