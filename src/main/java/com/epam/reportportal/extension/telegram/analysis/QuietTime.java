package com.epam.reportportal.extension.telegram.analysis;

import java.time.Duration;

/**
 * Counts how long the marks of a launch stay the same. The time while the marks cannot be read does not count: it says
 * nothing about the analysis.
 */
final class QuietTime {

  private String digest;
  private long quiet;
  private long looked;

  /**
   * @param now nanoseconds, as in every method of this class
   */
  QuietTime(long now) {
    looked = now;
  }

  /**
   * @param current the digest of the marks as they are now
   * @return how long the marks have been the same
   */
  Duration add(String current, long now) {
    quiet = current.equals(digest) ? quiet + now - looked : 0;
    digest = current;
    looked = now;
    return Duration.ofNanos(quiet);
  }

  void leaveOut(long now) {
    looked = now;
  }
}
