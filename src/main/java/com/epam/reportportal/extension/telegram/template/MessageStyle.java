package com.epam.reportportal.extension.telegram.template;

import com.epam.reportportal.extension.telegram.utils.TelegramHtml;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BinaryOperator;
import java.util.stream.Stream;
import org.apache.commons.lang3.StringUtils;

/**
 * How a rule wants the values of a message written. What is not set, or is set wrong, gets its default, so that a mistake
 * in a setting does not cost a message.
 *
 * @param zone        the zone of a time whose format names none
 * @param language    the language of the names of months and days
 * @param failureLine the line of one test in {@code newFailures.list}: Telegram HTML with {@code {name}} and
 *                    {@code {link}}, written as in {@link MessageRenderer}
 * @param problems    the settings that are wrong and why
 */
public record MessageStyle(ZoneId zone, Locale language, String failureLine, List<String> problems) {

  private static final String TIME_ZONE = "UTC";
  private static final String LANGUAGE = "en";
  private static final String FAILURE_LINE = "• <a href=\"{link}\">{name}</a>";

  /**
   * Much more than one line of a message needs; it is filled for every test.
   */
  private static final int LINE_LENGTH = 1000;

  public static final MessageStyle DEFAULT = of("", "", "");

  /**
   * @param timeZone    whatever {@link ZoneId} knows: a name or an offset; may be blank, as the others
   * @param language    a code such as {@code ru} or {@code pt-BR}
   * @param failureLine see above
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
      problems.add("there is no time zone \"" + name + "\"");
      return ZoneId.of(TIME_ZONE);
    }
  }

  private static Locale readLanguage(String code, List<String> problems) {
    Locale language = Locale.forLanguageTag(code.replace('_', '-'));
    boolean isKnown = !language.getLanguage().isEmpty() && Stream.of(Locale.getAvailableLocales())
        .anyMatch(known -> known.getLanguage().equals(language.getLanguage()));
    if (!isKnown) {
      problems.add("there is no language \"" + code + "\"");
    }
    return isKnown ? language : Locale.forLanguageTag(LANGUAGE);
  }

  /**
   * The line is checked alone, since the list may be cut after any of its lines.
   */
  private static String readFailureLine(String line, List<String> problems) {
    List<String> wrong = new ArrayList<>();
    if (line.length() > LINE_LENGTH) {
      wrong.add("longer than " + LINE_LENGTH + " characters");
    } else {
      BinaryOperator<String> sample = (key, format) -> writeTest(key, format, "a test", "https://reportportal.example");
      try {
        MessageRenderer.findUnresolved(line, sample).forEach(braces -> wrong.add("only name and link are known, not \""
            + StringUtils.strip(StringUtils.substringBefore(braces, "|"), "${}#/? ") + "\""));
        wrong.addAll(TelegramHtml.findProblems(MessageRenderer.render(line, sample)));
      } catch (RuntimeException e) {
        wrong.add("a format is a number of letters or a text for a value");
      }
    }
    wrong.stream().distinct().map("the line of a failed test: "::concat).forEach(problems::add);
    return wrong.isEmpty() ? line : FAILURE_LINE;
  }

  /**
   * @param link of the test, empty when the address of ReportPortal is not known: then its name is no link
   */
  String writeFailure(String name, String link) {
    String line = MessageRenderer.render(failureLine, (key, format) -> writeTest(key, format, name, link));
    return link.isEmpty() ? TelegramHtml.removeEmptyLinks(line) : line;
  }

  private static String writeTest(String key, String format, String name, String link) {
    return switch (key) {
      case "name" -> ValueFormat.DEFAULT.write(name, format);
      case "link" -> format.isEmpty() ? TelegramHtml.escape(link) : ValueFormat.DEFAULT.write(link, format);
      default -> null;
    };
  }
}
