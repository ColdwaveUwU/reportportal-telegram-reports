package com.epam.reportportal.extension.telegram.launch;

import com.epam.reportportal.extension.telegram.template.Choices;
import com.epam.reportportal.extension.telegram.template.KeyWriter;
import com.epam.reportportal.extension.telegram.template.MistakeException;
import com.epam.reportportal.extension.telegram.template.TelegramHtml;
import com.epam.reportportal.extension.telegram.template.Value;
import com.epam.reportportal.extension.telegram.template.ValueFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Writes the values of a launch into a message. When a format does not suit a value, the value is written without it, and
 * the format is added to the problems.
 */
public final class ValueWriter implements KeyWriter {

  private final LaunchValues values;
  private final ValueFormat format;
  private final Set<String> problems;
  private final Choices choices;

  /**
   * Limits a list to as many tests as a message has characters.
   */
  public ValueWriter(LaunchValues values) {
    this(values, new ValueFormat(values.getStyle().zone(), values.getStyle().language(), TelegramHtml.LENGTH_LIMIT,
        ValueFormat.NO_LIMIT), new LinkedHashSet<>(), new Choices());
  }

  private ValueWriter(LaunchValues values, ValueFormat format, Set<String> problems, Choices choices) {
    this.values = values;
    this.format = format;
    this.problems = problems;
    this.choices = choices;
  }

  /**
   * @param tests   the largest number of tests in a list, whatever the format says
   * @param letters the largest number of characters in a text, whatever the format says
   * @return a writer with other limits; both writers collect the same problems
   */
  public ValueWriter withLimits(int tests, int letters) {
    return new ValueWriter(values, format.withLimits(tests, letters), problems, choices);
  }

  public LaunchValues getValues() {
    return values;
  }

  @Override
  public Optional<Value> find(String key) {
    return values.findInTime(key);
  }

  @Override
  public String write(String key, Value value, String asked) {
    if (ValueFormat.hasChoice(asked)) {
      return choices.choose(key, asked, value, format).orElseGet(() -> format.write(value, ""));
    }
    try {
      return format.write(value, asked);
    } catch (MistakeException e) {
      /* The template takes too much time: that is no fault of the format. */
      throw e;
    } catch (RuntimeException e) {
      problems.add(MistakeException.quote(asked) + " is no format for " + MistakeException.quote(key));
      return format.write(value, "");
    }
  }

  /**
   * @return the formats that did not suit the values written so far
   */
  public List<String> getProblems() {
    return List.copyOf(problems);
  }

  /**
   * @return all the values as plain text by their keys, for the list on the settings page
   */
  public Map<String, String> toPlainText() {
    Map<String, String> texts = new LinkedHashMap<>();
    values.getKeys().forEach(key -> texts.put(key, describe(key)));
    return texts;
  }

  /**
   * @return an empty text when the template has taken too much time and the value is not ready yet
   */
  private String describe(String key) {
    try {
      return TelegramHtml.toPlainText(write(key, values.find(key).orElseThrow(), ""));
    } catch (MistakeException e) {
      return "";
    }
  }
}
