package com.epam.reportportal.extension.telegram.message;

import com.epam.reportportal.extension.telegram.launch.LaunchValues;
import com.epam.reportportal.extension.telegram.launch.ValueWriter;
import com.epam.reportportal.extension.telegram.template.KeyWriter;
import com.epam.reportportal.extension.telegram.template.MessageRenderer;
import com.epam.reportportal.extension.telegram.template.MessageRenderer.Placeholder;
import com.epam.reportportal.extension.telegram.template.TelegramHtml;
import com.epam.reportportal.extension.telegram.template.TestList;
import com.epam.reportportal.extension.telegram.template.Value;
import com.epam.reportportal.extension.telegram.template.ValueFormat;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.IntPredicate;
import java.util.stream.Collectors;

/**
 * Fills a template and shortens the result until Telegram accepts it. First it shortens {@code newFailures.list}, then the
 * long texts. It never cuts a value inside a tag, such as the address of a link.
 */
final class MessageFitter {

  /**
   * Texts are not cut below this length. A message of many short beginnings says less than a message without its end.
   */
  private static final int SHORTEST_TEXT = 100;

  /**
   * Cuts long texts, except the values inside tags.
   */
  private record Cutter(KeyWriter whole, KeyWriter cut, Set<String> keysInTags) implements KeyWriter {

    @Override
    public Optional<Value> find(String key) {
      return whole.find(key);
    }

    @Override
    public String write(String key, Value value, String format) {
      return (keysInTags.contains(key) ? whole : cut).write(key, value, format);
    }

    private boolean isCut(Placeholder place) {
      return !write(place.key(), place.format()).equals(whole.write(place.key(), place.format()));
    }
  }

  private final String text;
  private final ValueWriter values;
  private final Notes notes;

  private MessageFitter(String text, ValueWriter values, Notes notes) {
    this.text = text;
    this.values = values;
    this.notes = notes;
  }

  /**
   * @return the shortened message; it may still be too long when the template itself is too long, or even
   *     {@link MessageRenderer#isOverfull overfull} when it repeats its values too many times
   */
  static String fill(String template, ValueWriter values, Notes notes) {
    return new MessageFitter(MessageRenderer.resolve(template, values), values, notes).fit();
  }

  private String fit() {
    String whole = fill(values);
    if (TelegramHtml.isShortEnough(whole)) {
      return whole;
    }
    int tests = findNumberOfTests();
    String shorter = fill(values.withLimits(tests, ValueFormat.NO_LIMIT));
    if (!shorter.equals(whole)) {
      notes.add(describe(LaunchValues.NEW_FAILURES_LIST + " is", tests, tests == 1 ? "test" : "tests"));
    }
    return TelegramHtml.isShortEnough(shorter) ? shorter : cutTexts(tests);
  }

  /**
   * @return {@link ValueFormat#NO_LIMIT} when the message has no list, or its list has at most one test
   */
  private int findNumberOfTests() {
    boolean hasList = MessageRenderer.findPlaceholders(text).stream()
        .anyMatch(place -> LaunchValues.NEW_FAILURES_LIST.equals(place.key()));
    if (hasList && values.find(LaunchValues.NEW_FAILURES_LIST).orElseThrow() instanceof TestList list
        && list.lines().size() > 1) {
      return findLargest(1, Math.min(list.lines().size(), TelegramHtml.LENGTH_LIMIT),
          number -> TelegramHtml.isShortEnough(fill(values.withLimits(number, ValueFormat.NO_LIMIT))));
    }
    return ValueFormat.NO_LIMIT;
  }

  private String cutTexts(int tests) {
    Set<String> keysInTags = MessageRenderer.findPlaceholders(TelegramHtml.getTags(text)).stream().map(Placeholder::key)
        .collect(Collectors.toSet());
    int letters = findLargest(SHORTEST_TEXT, TelegramHtml.LENGTH_LIMIT,
        number -> TelegramHtml.isShortEnough(fill(createCutter(tests, number, keysInTags))));
    Cutter cutter = createCutter(tests, letters, keysInTags);
    Set<String> keys = MessageRenderer.findPlaceholders(text).stream().filter(cutter::isCut).map(Placeholder::key)
        .collect(Collectors.toCollection(TreeSet::new));
    if (!keys.isEmpty()) {
      notes.add(describe(String.join(", ", keys) + (keys.size() == 1 ? " is" : " are"), letters, "characters"));
    }
    return fill(cutter);
  }

  private Cutter createCutter(int tests, int letters, Set<String> keysInTags) {
    return new Cutter(values.withLimits(tests, ValueFormat.NO_LIMIT), values.withLimits(tests, letters), keysInTags);
  }

  private static String describe(String what, int limit, String unit) {
    return "The message is too long for Telegram: " + what + " cut to " + limit + " " + unit;
  }

  /**
   * Leaves an overfull text as it is, so that it stays too long.
   */
  private String fill(KeyWriter writer) {
    String filled = MessageRenderer.fill(text, writer);
    return MessageRenderer.isOverfull(filled) ? filled : clean(filled);
  }

  /**
   * Removes the empty addresses of links: Telegram refuses them. A link has no address when the address of ReportPortal is
   * not known.
   */
  static String clean(String filled) {
    return filled.replace(" href=\"\"", "").strip();
  }

  /**
   * @return the largest good number, or the lowest one when no number is good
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
