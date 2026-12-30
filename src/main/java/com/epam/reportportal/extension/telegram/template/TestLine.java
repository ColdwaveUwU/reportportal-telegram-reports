package com.epam.reportportal.extension.telegram.template;

import java.util.Optional;

/**
 * The values for the line of one test in {@code newFailures.list}.
 */
final class TestLine implements KeyWriter {

  private static final String NAME = "name";
  private static final String LINK = "link";

  private final String name;
  private final String link;
  private final Choices choices = new Choices();

  /**
   * @param link empty when the address of ReportPortal is not known
   */
  TestLine(String name, String link) {
    this.name = name;
    this.link = link;
  }

  /**
   * @return an example for checking the line of a rule
   */
  static TestLine createSample() {
    return new TestLine("a test", "https://reportportal.example");
  }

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
    if (ValueFormat.hasChoice(format)) {
      return choices.choose(key, format, value, ValueFormat.DEFAULT).orElseGet(() -> write(key, value, ""));
    }
    return LINK.equals(key) && format.isEmpty() ? TelegramHtml.escape(link) : ValueFormat.DEFAULT.write(value, format);
  }
}
