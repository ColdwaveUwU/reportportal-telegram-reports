package com.epam.reportportal.extension.telegram.launch;

import com.epam.reportportal.extension.telegram.comparison.LaunchComparison;
import com.epam.reportportal.extension.telegram.template.Missing;
import com.epam.reportportal.extension.telegram.template.Missing.Kind;
import com.epam.reportportal.extension.telegram.template.Value;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * What the comparison with the previous launch has given.
 *
 * @param values   by {@link ComparedValue#KEYS}
 * @param previous empty when there is no previous launch or the comparison has failed
 * @param isFailed whether the comparison has failed
 */
record LaunchChanges(Map<String, Value> values, Optional<LaunchFields> previous, boolean isFailed) {

  /**
   * @param total the number of all the tests of the launch
   * @param lines the lines of the new failed tests
   */
  static LaunchChanges of(LaunchComparison comparison, int total, List<String> lines, LaunchFields previous) {
    return new LaunchChanges(read(value -> value.read(comparison, lines, total)), Optional.of(previous), false);
  }

  static LaunchChanges ofNothing(boolean isFailed) {
    return new LaunchChanges(read(value -> new Missing(Kind.TESTS)), Optional.empty(), isFailed);
  }

  private static Map<String, Value> read(Function<ComparedValue, Value> reading) {
    return Stream.of(ComparedValue.values()).collect(Collectors.toMap(ComparedValue::getKey, reading));
  }
}
