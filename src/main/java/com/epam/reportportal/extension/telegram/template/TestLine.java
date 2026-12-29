package com.epam.reportportal.extension.telegram.template;

import java.util.Optional;

/**
 * The values for the line of one test in {@code newFailures.list}.
 *
 * @param link empty when the address of ReportPortal is not known
 */
record TestLine(String name, String link) implements KeyWriter {

  /**
   * An example for checking the line of a rule.
   */
  static final TestLine SAMPLE = new TestLine("a test", "https://reportportal.example");

  private static final String NAME = "name";
  private static final String LINK = "link";

  @Override
  public Optional<Value> find(String key) {
    return switch (key) {
      case NAME -> Optional.of(new Text(name));
      case LINK -> Optional.of(new Text(link));
      default -> Optional.empty();
    };
  }

  /**
   * Never cuts the link: an address without its end does not work.
   */
  @Override
  public String write(String key, Value value, String format) {
    return LINK.equals(key) && format.isEmpty() ? TelegramHtml.escape(link) : ValueFormat.DEFAULT.write(value, format);
  }
}
