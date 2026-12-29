package com.epam.reportportal.extension.telegram.comparison;

import com.epam.ta.reportportal.entity.launch.Launch;
import java.util.List;

/**
 * The difference between a launch and the previous one.
 *
 * @param newFailed the tests that failed now and did not fail before
 * @param fixed     the number of tests that failed before and passed now
 */
public record LaunchComparison(Launch previous, List<FailedTest> newFailed, int fixed) {

  /**
   * @param path the ids of the parent suites and of the test, joined by dots
   */
  public record FailedTest(String name, String path) {

  }
}
