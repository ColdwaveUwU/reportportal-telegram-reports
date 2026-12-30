package com.epam.reportportal.extension.telegram.template;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import org.apache.commons.lang3.StringUtils;

/**
 * Fills a message template with values:
 * <ul>
 * <li>{@code {name}} or {@code ${name}} - the value;</li>
 * <li>{@code {name|format}} - the value in a format, see {@link ValueFormat};</li>
 * <li>{@code {name?}} - the value; its line is removed when the value {@link Value#isNothing is nothing};</li>
 * <li>{@code [, called {name?}]} - only the text in the brackets is removed;</li>
 * <li>{@code {#name}...{/name}} - the text between the tags is removed, even several lines.</li>
 * </ul>
 *
 * A removed line leaves no gap. Braces with an unknown key stay in the text, so that the author sees the mistake.
 */
public final class MessageRenderer {

  /**
   * Mark the places where something was kept or removed. With them the renderer tells an emptied line from a blank line of
   * the template.
   */
  private static final String KEPT = "\u0001";
  private static final String CUT = "\u0002";

  /**
   * Ten times more than Telegram takes, so what is left out after it could never be sent. A short template may repeat long
   * values, and the whole text would take all the memory of the server.
   */
  private static final int LONGEST = 10 * TelegramHtml.SIZE_LIMIT;
  private static final int MAX_DEPTH = 100;

  /**
   * A value in a template.
   *
   * @param format empty when the template has no format
   */
  public record Placeholder(String key, String format) {

    private static Placeholder of(MatchResult match) {
      return new Placeholder(match.group(2), StringUtils.removeStart(Objects.toString(match.group(4), ""), "|"));
    }
  }

  /**
   * An opened section that waits for its closing tag, with the place of its opening tag in the text.
   */
  private record OpenTag(String key, int start, int end) {

  }

  /**
   * Shows every value and writes it only to check the format. So no part of a template is skipped.
   */
  private record Check(KeyWriter values) implements KeyWriter {

    private static final String WRITTEN = "1";
    private static final Value SHOWN = new Text(WRITTEN);

    @Override
    public Optional<Value> find(String key) {
      return values.find(key).map(value -> SHOWN);
    }

    @Override
    public String write(String key, Value value, String format) {
      values.write(key, format);
      return WRITTEN;
    }
  }

  private final KeyWriter values;

  private MessageRenderer(KeyWriter values) {
    this.values = values;
  }

  public static String render(String template, KeyWriter values) {
    return fill(resolve(template, values), values);
  }

  /**
   * Removes the parts that must not be shown. The values are not written yet, so the result can be filled several times.
   */
  public static String resolve(String template, KeyWriter values) {
    return new MessageRenderer(values).resolve(template);
  }

  /**
   * Writes the values into a resolved text. Stops when the result {@link #isOverfull is overfull}: it is only a beginning
   * then, and it is still too long for Telegram.
   */
  public static String fill(String text, KeyWriter values) {
    StringBuilder result = new StringBuilder();
    Matcher place = Keys.VALUE.matcher(text);
    int position = 0;
    while (!isOverfull(result) && place.find()) {
      Placeholder found = Placeholder.of(place);
      result.append(text, position, place.start())
          .append(values.write(found.key(), found.format()).orElseGet(place::group));
      position = place.end();
    }
    return isOverfull(result) ? result.toString() : result.append(text, position, text.length()).toString();
  }

  /**
   * Tells whether a filled text is so long that its end is left out.
   */
  public static boolean isOverfull(CharSequence filled) {
    return filled.length() > LONGEST;
  }

  /**
   * @return the values that {@link #fill} would write, in the order of the text
   */
  public static List<Placeholder> findPlaceholders(String text) {
    return Keys.VALUE.matcher(text).results().map(Placeholder::of).toList();
  }

  /**
   * Finds the braces that stay in the message: an unknown key, a text that is not a key, or a section tag without its pair.
   * The method writes every value of the template on the way, even in the removed parts, so the writer finds all the wrong
   * formats.
   */
  public static List<String> findUnresolved(String template, KeyWriter values) {
    return Keys.findBraces(render(template, new Check(values)));
  }

  private String resolve(String template) {
    List<String> lines = new ArrayList<>();
    boolean isGap = false;
    /* Known only after a gap has needed it: filling the same line for every blank line after it would take minutes. */
    Optional<Boolean> isLastBlank = Optional.empty();
    for (String line : resolveSections(template).split("\n", -1)) {
      String marked = resolveBrackets(line);
      String text = marked.replace(KEPT, "").replace(CUT, "");
      boolean isHidden = hidesItself(text);
      if (isHidden || (text.isBlank() && !text.equals(marked))) {
        isGap |= isHidden || marked.contains(CUT);
        continue;
      }
      if (isGap && text.isBlank()) {
        isLastBlank = isLastBlank.or(() -> Optional.of(lines.isEmpty() || fill(lines.getLast(), values).isBlank()));
        if (isLastBlank.get()) {
          continue;
        }
      }
      lines.add(text);
      isGap = false;
      isLastBlank = Optional.empty();
    }
    return String.join("\n", lines);
  }

  /**
   * Keeps or removes the sections, the inner ones first. A tag without its pair or with an unknown key stays as ordinary
   * text.
   */
  private String resolveSections(String template) {
    StringBuilder result = new StringBuilder();
    List<OpenTag> open = new ArrayList<>();
    Matcher tag = Keys.TAG.matcher(template);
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
      Optional<Value> value = values.find(key);
      if (index >= 0 && value.isPresent()) {
        String body = result.substring(open.get(index).end(), start);
        result.replace(open.get(index).start(), result.length(), value.get().isNothing() ? CUT : KEPT + body + KEPT);
        open.subList(index, open.size()).clear();
      }
    }
    return result.append(template.substring(position)).toString();
  }

  /**
   * Keeps or removes the brackets that contain a value with {@code ?}. Other brackets are ordinary text, and so are the
   * outer ones of too many: every bracket is searched for values as a whole.
   */
  private String resolveBrackets(String line) {
    StringBuilder result = new StringBuilder();
    Deque<Integer> open = new ArrayDeque<>();
    for (char symbol : line.toCharArray()) {
      result.append(symbol);
      if (symbol == '[') {
        open.push(result.length() - 1);
        if (open.size() > MAX_DEPTH) {
          open.removeLast();
        }
      } else if (symbol == ']' && !open.isEmpty()) {
        int start = open.pop();
        String text = result.substring(start + 1, result.length() - 1);
        if (!findOptional(text).isEmpty()) {
          result.replace(start, result.length(),
              hidesItself(text) ? CUT : KEPT + Keys.VALUE.matcher(text).replaceAll("$1$4}") + KEPT);
        }
      }
    }
    return result.toString();
  }

  private boolean hidesItself(String text) {
    List<Value> optional = findOptional(text);
    return !optional.isEmpty() && optional.stream().allMatch(Value::isNothing);
  }

  /**
   * @return the values that have {@code ?} in the text
   */
  private List<Value> findOptional(String text) {
    return Keys.VALUE.matcher(text).results().filter(match -> !match.group(3).isEmpty())
        .flatMap(match -> values.find(match.group(2)).stream()).toList();
  }
}
