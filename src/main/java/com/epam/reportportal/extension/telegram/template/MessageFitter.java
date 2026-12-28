package com.epam.reportportal.extension.telegram.template;

import com.epam.reportportal.extension.telegram.utils.TelegramHtml;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.function.IntPredicate;

/**
 * Fills a template so that Telegram takes the message: a launch with many failures is the one to be told about. First
 * {@code newFailures.list} gets shorter, then the long texts do. What stands in a tag, such as the address of a link, is
 * never cut.
 */
public final class MessageFitter {

  /**
   * A text is not made shorter than this: a message of nothing but beginnings says less than one without its end.
   */
  private static final int SHORTEST_TEXT = 100;

  private final String text;
  private final LaunchValues values;
  private final Set<String> keysInTags = new LinkedHashSet<>();
  private final Set<String> cutKeys = new TreeSet<>();

  private MessageFitter(String text, LaunchValues values) {
    this.text = text;
    this.values = values;
  }

  /**
   * @param notes is told what is shortened and to how many tests or letters
   * @return the message as short as it can be made; longer than Telegram takes when the template itself is
   */
  public static String fill(String template, LaunchValues values, Consumer<String> notes) {
    return new MessageFitter(MessageRenderer.resolve(template, values::write), values).fill(notes);
  }

  private String fill(Consumer<String> notes) {
    Set<String> keys = new LinkedHashSet<>();
    String whole = clean(MessageRenderer.fill(text, (key, format) -> {
      keys.add(key);
      return values.write(key, format);
    }));
    if (TelegramHtml.isShortEnough(whole)) {
      return whole;
    }
    int tests = Integer.MAX_VALUE;
    if (keys.contains(LaunchValues.NEW_FAILURES_LIST)
        && values.get(LaunchValues.NEW_FAILURES_LIST) instanceof List<?> list && list.size() > 1) {
      tests = findLargest(1, Math.min(list.size(), TelegramHtml.LENGTH_LIMIT),
          number -> TelegramHtml.isShortEnough(fill(number, Integer.MAX_VALUE)));
      String shorter = fill(tests, Integer.MAX_VALUE);
      if (!shorter.equals(whole)) {
        notes.accept("The message is too long for Telegram: " + LaunchValues.NEW_FAILURES_LIST + " is cut to " + tests
            + (tests == 1 ? " test" : " tests"));
      }
      if (TelegramHtml.isShortEnough(shorter)) {
        return shorter;
      }
    }
    MessageRenderer.fill(TelegramHtml.getTags(text), (key, format) -> {
      keysInTags.add(key);
      return "";
    });
    int listed = tests;
    int letters = findLargest(SHORTEST_TEXT, TelegramHtml.LENGTH_LIMIT,
        number -> TelegramHtml.isShortEnough(fill(listed, number)));
    String shortest = fill(listed, letters);
    if (!cutKeys.isEmpty()) {
      notes.accept("The message is too long for Telegram: " + String.join(", ", cutKeys)
          + (cutKeys.size() == 1 ? " is" : " are") + " cut to " + letters + " characters");
    }
    return shortest;
  }

  private String fill(int tests, int letters) {
    cutKeys.clear();
    return clean(MessageRenderer.fill(text, (key, format) -> {
      String whole = values.write(key, format, tests, Integer.MAX_VALUE);
      if (letters == Integer.MAX_VALUE || keysInTags.contains(key)) {
        return whole;
      }
      String cut = values.write(key, format, tests, letters);
      if (cut != null && !cut.equals(whole)) {
        cutKeys.add(key);
      }
      return cut;
    }));
  }

  /**
   * Without the address of ReportPortal a link has none, and Telegram refuses an empty one.
   */
  private static String clean(String message) {
    return message.replace(" href=\"\"", "").strip();
  }

  /**
   * @return the largest number that is good, the lowest one when none is
   */
  private static int findLargest(int lowest, int highest, IntPredicate isGood) {
    int low = lowest;
    int high = highest;
    while (low < high) {
      int middle = (low + high + 1) >>> 1;
      if (isGood.test(middle)) {
        low = middle;
      } else {
        high = middle - 1;
      }
    }
    return low;
  }
}
