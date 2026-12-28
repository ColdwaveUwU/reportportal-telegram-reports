package com.epam.reportportal.extension.telegram.template;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.function.BinaryOperator;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.commons.lang3.StringUtils;

/**
 * Fills a message template with values by their keys.
 * <ul>
 * <li>{@code {name}}, or {@code ${name}} - the value;</li>
 * <li>{@code {name|format}} - the value written in a given way, see {@link ValueFormat};</li>
 * <li>{@code {name?}} - the same, but its line is left out when the value is empty, zero or false;</li>
 * <li>{@code [, called {name?}]} - only the text in the brackets is left out;</li>
 * <li>{@code {#name}...{/name}} - the text between, of several lines too, is left out.</li>
 * </ul>
 * A line left out leaves no gap behind. Braces with a key that has no value stay as written, so that a typo is seen.
 */
public final class MessageRenderer {

  /**
   * The key of an attribute is any text. Nothing is read twice here, or a long row of spaces would take minutes.
   */
  private static final String KEY = " *+((?:previous\\.)?attributes\\.[^{}|\\n ?]++(?:[ ?]++[^{}|\\n ?]++)*+"
      + "|[\\p{L}_][\\w$.:-]*+) *+";
  private static final String FORMAT = "(\\|[^{}\\n]*)?";
  private static final Pattern VALUE = Pattern.compile("(\\$?\\{" + KEY + ")(\\??)" + FORMAT + "}");
  private static final Pattern TAG = Pattern.compile("\\$?\\{([#/])" + KEY + "}");
  private static final Pattern ANY_BRACES = Pattern.compile("\\$\\{[^{}]*}|\\{ *+[#/]? *+[\\p{L}_][^{}\\n]*}");
  private static final Pattern NOTHING = Pattern.compile("\\s*|0([.,]0+)?%?|false");

  /**
   * Stand in a line where something was, so that a line with nothing else is told from a blank one of the template.
   */
  private static final String KEPT = "\u0001";
  private static final String CUT = "\u0002";

  /**
   * A {@code {#key}} waiting for its pair, with its place in the text.
   */
  private record OpenTag(String key, int start, int end) {

  }

  private final BinaryOperator<String> values;

  private MessageRenderer(BinaryOperator<String> values) {
    this.values = values;
  }

  /**
   * @param values writes the value of a key by a format as Telegram HTML, null for an unknown key; the format is empty
   *               when the template has none
   */
  public static String render(String template, BinaryOperator<String> values) {
    return fill(resolve(template, values), values);
  }

  /**
   * Leaves out what is not shown. The values that stay are not written yet, so the text can be filled more than once.
   */
  static String resolve(String template, BinaryOperator<String> values) {
    return new MessageRenderer(values).resolve(template);
  }

  /**
   * Writes the values in a resolved text.
   */
  static String fill(String text, BinaryOperator<String> values) {
    return VALUE.matcher(text).replaceAll(match -> {
      String value = values.apply(match.group(2), StringUtils.removeStart(Objects.toString(match.group(4), ""), "|"));
      return Matcher.quoteReplacement(value == null ? match.group() : value);
    });
  }

  /**
   * Finds the braces that stay as written: with an unknown key, with something that is no key at all, or a {@code #} or
   * {@code /} without its pair. Every value of the template is asked for on the way, those of the texts left out as well.
   */
  public static List<String> findUnresolved(String template, BinaryOperator<String> values) {
    String filled = render(template, (key, format) -> values.apply(key, format) == null ? null : "1");
    return ANY_BRACES.matcher(filled).results().map(MatchResult::group).distinct().toList();
  }

  private String resolve(String template) {
    List<String> lines = new ArrayList<>();
    boolean isGap = false;
    for (String line : resolveSections(template).split("\n", -1)) {
      String marked = resolveBrackets(line);
      String text = marked.replace(KEPT, "").replace(CUT, "");
      boolean isHidden = hidesItself(text);
      if (isHidden || (text.isBlank() && !text.equals(marked))) {
        isGap |= isHidden || marked.contains(CUT);
      } else if (!isGap || !text.isBlank() || !(lines.isEmpty() || fill(lines.getLast(), values).isBlank())) {
        lines.add(text);
        isGap = false;
      }
    }
    return String.join("\n", lines);
  }

  /**
   * Keeps or cuts the sections, the inner ones first; a tag without its pair or with an unknown key is ordinary text.
   */
  private String resolveSections(String template) {
    StringBuilder result = new StringBuilder();
    List<OpenTag> open = new ArrayList<>();
    Matcher tag = TAG.matcher(template);
    int position = 0;
    while (tag.find()) {
      result.append(template, position, tag.start());
      position = tag.end();
      String key = tag.group(2);
      int start = result.length();
      result.append(tag.group());
      if ("#".equals(tag.group(1))) {
        open.add(new OpenTag(key, start, result.length()));
        continue;
      }
      int index = open.stream().map(OpenTag::key).toList().lastIndexOf(key);
      String value = values.apply(key, "");
      if (index >= 0 && value != null) {
        String body = result.substring(open.get(index).end(), start);
        result.replace(open.get(index).start(), result.length(), isShown(value) ? KEPT + body + KEPT : CUT);
        open.subList(index, open.size()).clear();
      }
    }
    return result.append(template.substring(position)).toString();
  }

  /**
   * Keeps or cuts the texts in brackets that hold a value with {@code ?}; other brackets are ordinary text.
   */
  private String resolveBrackets(String line) {
    StringBuilder result = new StringBuilder();
    Deque<Integer> open = new ArrayDeque<>();
    for (char symbol : line.toCharArray()) {
      result.append(symbol);
      if (symbol == '[') {
        open.push(result.length() - 1);
      } else if (symbol == ']' && !open.isEmpty()) {
        int start = open.pop();
        String text = result.substring(start + 1, result.length() - 1);
        if (!getOptional(text).isEmpty()) {
          result.replace(start, result.length(),
              hidesItself(text) ? CUT : KEPT + VALUE.matcher(text).replaceAll("$1$4}") + KEPT);
        }
      }
    }
    return result.toString();
  }

  private boolean hidesItself(String text) {
    List<String> optional = getOptional(text);
    return !optional.isEmpty() && optional.stream().noneMatch(MessageRenderer::isShown);
  }

  /**
   * The values the text has with {@code ?}.
   */
  private List<String> getOptional(String text) {
    return VALUE.matcher(text).results().filter(match -> !match.group(3).isEmpty())
        .map(match -> values.apply(match.group(2), "")).filter(Objects::nonNull).toList();
  }

  private static boolean isShown(String value) {
    return !NOTHING.matcher(value).matches();
  }
}
