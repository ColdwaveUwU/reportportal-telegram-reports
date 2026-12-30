package com.epam.reportportal.extension.telegram.launch;

import com.epam.ta.reportportal.entity.launch.Launch;
import org.apache.commons.lang3.StringUtils;

/**
 * A launch that a message is about.
 *
 * @param project the name of the project
 * @param link    the address of the launch page, empty when the address of ReportPortal is not known. An address longer
 *                than {@link #LONGEST_LINK} is no address
 */
public record ReportedLaunch(String project, Launch launch, String link) {

  /**
   * Browsers and Telegram do not open longer ones. Every line of the failed tests repeats the address.
   */
  public static final int LONGEST_LINK = 2048;

  public ReportedLaunch {
    link = StringUtils.length(link) > LONGEST_LINK ? "" : StringUtils.defaultString(link);
  }

  /**
   * @param other a launch of the same project
   * @return the other launch with the link to its own page
   */
  ReportedLaunch replace(Launch other) {
    return new ReportedLaunch(project, other,
        link.isEmpty() ? "" : StringUtils.substringBeforeLast(link, "/") + "/" + other.getId());
  }

  /**
   * @param path the ids of the parent suites and of the test, joined by dots
   * @return the address of the test page, empty when the address of ReportPortal is not known
   */
  String getTestLink(String path) {
    return link.isEmpty() ? "" : link + "/" + path.replace('.', '/') + "/log";
  }
}
