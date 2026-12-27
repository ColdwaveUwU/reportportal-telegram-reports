package com.epam.reportportal.extension.telegram.comparison;

import java.util.List;

/**
 * What changed since the previous launch.
 *
 * @param newFailed the tests that failed now and did not fail then
 * @param fixed     how many tests that failed then passed now
 */
public record LaunchComparison(long previousId, long previousNumber, List<FailedTest> newFailed, int fixed) {

  /**
   * @param path the ids of the suites of the test and its own, joined by dots
   */
  public record FailedTest(String name, String path) {

  }
}
