package com.epam.reportportal.extension.telegram.launch;

import com.epam.reportportal.extension.telegram.comparison.LaunchComparison;
import com.epam.reportportal.extension.telegram.template.TestCount;
import com.epam.reportportal.extension.telegram.template.TestList;
import com.epam.reportportal.extension.telegram.template.Value;
import java.util.List;
import java.util.stream.Stream;

/**
 * The values that exist only in comparison with the previous launch. All of them are about tests.
 */
enum ComparedValue {
  NEW_FAILURES("newFailures", (comparison, lines, total) -> new TestCount(lines.size(), total)),
  NEW_FAILURES_LIST("newFailures.list", (comparison, lines, total) -> new TestList(lines, total)),
  FIXED("fixed", (comparison, lines, total) -> new TestCount(comparison.fixed(), total));

  static final List<String> KEYS = Stream.of(values()).map(ComparedValue::getKey).toList();

  private final String key;
  private final Reading reading;

  /**
   * Calculates the value; see {@link ComparedValue#read} for the parameters.
   */
  private interface Reading {

    Value read(LaunchComparison comparison, List<String> lines, int total);
  }

  ComparedValue(String key, Reading reading) {
    this.key = key;
    this.reading = reading;
  }

  String getKey() {
    return key;
  }

  /**
   * @param lines the lines of the new failed tests
   * @param total the number of all the tests of the launch
   */
  Value read(LaunchComparison comparison, List<String> lines, int total) {
    return reading.read(comparison, lines, total);
  }
}
