package com.epam.reportportal.extension.telegram.analysis;

import java.time.Duration;

/**
 * How long a rule waits for the auto-analysis of a launch.
 *
 * @param quiet the analysis is over when the defects have not changed for this time; zero means no wait
 * @param limit the longest wait
 */
public record Waiting(Duration quiet, Duration limit) {

  public static final Waiting NONE = new Waiting(Duration.ZERO, Duration.ZERO);
}
