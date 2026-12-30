package com.epam.reportportal.extension.telegram.template;

import java.util.List;
import java.util.regex.Pattern;

/**
 * A text value.
 *
 * @param parts one text, or all the values of an attribute: a launch may have several attributes with one key
 */
public record Text(List<String> parts) implements Value {

  /**
   * The default limit, taken from plugin-telegram. Two such texts still fit into one message.
   */
  private static final int LENGTH = 1970;

  /**
   * The largest limit, whatever the format says: one character more than a message has, so that such a text is still too
   * long and is shortened with a note.
   */
  private static final int LONGEST = TelegramHtml.LENGTH_LIMIT + 1;

  /**
   * The texts that count as nothing. All the attributes are texts, so zero and {@code false} are here too.
   */
  private static final Pattern NOTHING = Pattern.compile("0([.,]0+)?%?|0s|false", Pattern.CASE_INSENSITIVE);

  public Text(String whole) {
    this(List.of(whole));
  }

  public String whole() {
    return String.join(", ", parts);
  }

  @Override
  public String write(String format, ValueFormat how) {
    String text = whole();
    if (text.isEmpty() || (format.isEmpty() && text.length() <= Math.min(how.letters(), LENGTH))) {
      return TelegramHtml.escape(text);
    }
    int asked = Math.min(LONGEST, ValueFormat.readNumber(format, LENGTH));
    return TelegramHtml.escape(cut(text, Math.min(how.letters(), asked)));
  }

  /**
   * Counts code points and not chars: Telegram refuses a message with a half of an emoji.
   */
  private static String cut(String text, int limit) {
    return text.codePointCount(0, text.length()) <= limit ? text
        : text.substring(0, text.offsetByCodePoints(0, limit - 1)) + "…";
  }

  @Override
  public boolean isNothing() {
    String text = whole().strip();
    return text.isEmpty() || NOTHING.matcher(text).matches();
  }
}
