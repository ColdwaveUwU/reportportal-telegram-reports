package com.epam.reportportal.extension.telegram.message;

import com.epam.reportportal.extension.telegram.template.TelegramHtml;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Cuts the end of a message that is too long and closes the tags that are still open.
 */
final class EndCutter {

  /**
   * One tag, one entity or one character. The groups are the same as in {@link TelegramHtml#TAG}.
   */
  private static final Pattern PART = Pattern.compile(TelegramHtml.TAG + "|&#?\\w+;|.", Pattern.DOTALL);
  private static final String CUT = "…";

  private final StringBuilder kept = new StringBuilder();
  private final Deque<String> open = new ArrayDeque<>();

  /**
   * The length and the size of the kept text, including the text after it and the closing tags it still needs.
   */
  private int length;
  private int size;

  private EndCutter(String after) {
    length = CUT.length() + TelegramHtml.toPlainText(after).length();
    size = TelegramHtml.getSize(CUT) + TelegramHtml.getSize(after);
  }

  /**
   * @param after a text that follows the message and must not be cut, may be empty
   */
  static String cut(String message, String after) {
    EndCutter cutter = new EndCutter(after);
    Matcher part = PART.matcher(message);
    boolean isRoom = true;
    while (isRoom && part.find()) {
      isRoom = cutter.keep(part.group(), part.group(1), part.group(2));
    }
    return cutter.kept + CUT + cutter.open.stream().map(EndCutter::close).collect(Collectors.joining()) + after;
  }

  /**
   * @param slash {@code /} for a closing tag, null when the part is not a tag
   * @param name  the name of the tag, null when the part is not a tag
   * @return false when there is no room for the part
   */
  private boolean keep(String part, String slash, String name) {
    boolean isOpening = name != null && slash.isEmpty();
    length += name == null ? TelegramHtml.toPlainText(part).length() : 0;
    size += TelegramHtml.getSize(part) + (isOpening ? TelegramHtml.getSize(close(name)) : 0);
    if (length > TelegramHtml.LENGTH_LIMIT || size > TelegramHtml.SIZE_LIMIT) {
      return false;
    }
    if (isOpening) {
      open.push(name);
    } else if (name != null && !open.isEmpty()) {
      size -= TelegramHtml.getSize(close(open.pop()));
    }
    kept.append(part);
    return true;
  }

  private static String close(String tag) {
    return "</" + tag + ">";
  }
}
