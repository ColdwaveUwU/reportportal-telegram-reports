package com.epam.reportportal.extension.telegram;

import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.function.Supplier;

/**
 * Checks that some work does not take minutes. It measures the time of the processor, not the time on the clock: a busy
 * computer must not fail the test.
 */
public final class TestSpeed {

  private static final Duration PROCESSOR_LIMIT = Duration.ofSeconds(5);

  /**
   * Stops work that would never end.
   */
  private static final Duration CLOCK_LIMIT = Duration.ofMinutes(2);

  private TestSpeed() {
  }

  /**
   * @param name what is checked, for the message of the failure
   */
  public static <T> T runQuickly(String name, Supplier<T> work) {
    return assertTimeoutPreemptively(CLOCK_LIMIT, () -> {
      long start = readProcessorTime();
      T result = work.get();
      Duration spent = Duration.ofNanos(readProcessorTime() - start);
      assertTrue(spent.compareTo(PROCESSOR_LIMIT) < 0, name + " takes " + spent);
      return result;
    }, name);
  }

  private static long readProcessorTime() {
    return ManagementFactory.getThreadMXBean().getCurrentThreadCpuTime();
  }
}
