package com.epam.reportportal.extension.telegram.template;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import org.apache.commons.lang3.StringUtils;

/**
 * How a rule writes the values in a message. A missing or wrong setting gets its default, so a mistake in it does not stop
 * the message.
 *
 * @param zone        the time zone for a time whose format has no zone
 * @param language    the language of month and day names
 * @param failureLine the line of one test in {@code newFailures.list}: a template in Telegram HTML with {@code {name}} and
 *                    {@code {link}}
 * @param problems    explains which settings are wrong
 */
public record MessageStyle(ZoneId zone, Locale language, String failureLine, List<String> problems) {

  public static final MessageStyle DEFAULT = of("", "", "");

  private static final String TIME_ZONE = "Europe/Moscow";
  private static final String LANGUAGE = "en";
  private static final String FAILURE_LINE = "• <a href=\"{link}\">{name}</a>";

  /**
   * Much more than a line needs. The line is filled for every test, so a long one would be slow.
   */
  private static final int LINE_LENGTH = 1000;

  /**
   * @param timeZone    a zone name or an offset, as {@link ZoneId} reads it; may be blank
   * @param language    a code such as {@code ru} or {@code pt-BR}; may be blank
   * @param failureLine a template of the line; may be blank
   */
  public static MessageStyle of(String timeZone, String language, String failureLine) {
    List<String> problems = new ArrayList<>();
    return new MessageStyle(readZone(StringUtils.defaultIfBlank(timeZone, TIME_ZONE), problems),
        readLanguage(StringUtils.defaultIfBlank(language, LANGUAGE), problems),
        readFailureLine(StringUtils.defaultIfBlank(failureLine, FAILURE_LINE), problems), List.copyOf(problems));
  }

  private static ZoneId readZone(String name, List<String> problems) {
    try {
      return ZoneId.of(name);
    } catch (DateTimeException e) {
      problems.add("there is no time zone " + MistakeException.quote(name));
      return ZoneId.of(TIME_ZONE);
    }
  }

  private static Locale readLanguage(String code, List<String> problems) {
    Locale language = Locale.forLanguageTag(code.replace('_', '-'));
    boolean isKnown = !language.getLanguage().isEmpty() && Stream.of(Locale.getAvailableLocales())
        .anyMatch(known -> known.getLanguage().equals(language.getLanguage()));
    if (!isKnown) {
      problems.add("there is no language " + MistakeException.quote(code));
    }
    return isKnown ? language : Locale.forLanguageTag(LANGUAGE);
  }

  /**
   * Checks the line alone: the list may be cut after any line, so every line must have all its tags closed.
   */
  private static String readFailureLine(String line, List<String> problems) {
    List<String> wrong = new ArrayList<>();
    if (line.length() > LINE_LENGTH) {
      wrong.add("longer than " + LINE_LENGTH + " characters");
    } else {
      try {
        MessageRenderer.findUnresolved(line, TestLine.createSample()).forEach(braces ->
            wrong.add("only name and link are known, not \"" + Keys.readInTemplate(braces) + "\""));
        wrong.addAll(HtmlProblems.find(MessageRenderer.render(line, TestLine.createSample())));
      } catch (RuntimeException e) {
        wrong.add("a format is a number of letters or a text for a value");
      }
    }
    wrong.stream().distinct().map("the line of a failed test: "::concat).forEach(problems::add);
    return wrong.isEmpty() ? line : FAILURE_LINE;
  }

  /**
   * A line that Telegram would never take gives way to the usual one: a template of a line may repeat a long name.
   *
   * @param link the address of the test page. When it is empty, the name of the test is written without a link
   */
  public String writeFailure(String name, String link) {
    String own = writeFailure(failureLine, name, link);
    return own.length() > TelegramHtml.SIZE_LIMIT ? writeFailure(FAILURE_LINE, name, link) : own;
  }

  private static String writeFailure(String template, String name, String link) {
    String line = MessageRenderer.render(template, new TestLine(name, link));
    return link.isEmpty() ? TelegramHtml.removeEmptyLinks(line) : line;
  }
}
