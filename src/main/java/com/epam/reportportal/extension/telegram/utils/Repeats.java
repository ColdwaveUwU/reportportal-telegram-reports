package com.epam.reportportal.extension.telegram.utils;

import java.time.Duration;
import java.util.Optional;

/**
 * Calculates the pauses between retries. They get longer, and the retries stop after half an hour: later the report is no
 * longer news.
 */
public final class Repeats {

  private static final Duration FIRST_PAUSE = Duration.ofSeconds(5);
  private static final Duration LONGEST_PAUSE = Duration.ofMinutes(5);
  private static final Duration LIMIT = Duration.ofMinutes(30);
  /**
   * Prevents an overflow. The pause reaches its maximum much earlier.
   */
  private static final int MAX_DOUBLINGS = 10;

  private Repeats() {
  }

  /**
   * @param attempts the number of failed attempts, at least 1
   * @param age      the time since the first attempt
   * @return the pause before the next attempt, empty when there are no more attempts
   */
  public static Optional<Duration> findPause(int attempts, Duration age) {
    Duration pause = FIRST_PAUSE.multipliedBy(1L << Math.min(attempts - 1, MAX_DOUBLINGS));
    return keepWithinLimit(pause.compareTo(LONGEST_PAUSE) > 0 ? LONGEST_PAUSE : pause, age);
  }

  /**
   * @param pause the pause that Telegram asks for
   * @param age   the time since the first attempt
   * @return empty when the next attempt would be too late
   */
  public static Optional<Duration> keepWithinLimit(Duration pause, Duration age) {
    return pause.compareTo(LIMIT.minus(age)) > 0 ? Optional.empty() : Optional.of(pause);
  }
}
