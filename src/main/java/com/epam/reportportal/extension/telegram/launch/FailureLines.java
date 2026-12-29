package com.epam.reportportal.extension.telegram.launch;

import com.epam.reportportal.extension.telegram.comparison.LaunchComparison.FailedTest;
import com.epam.reportportal.extension.telegram.template.MessageStyle;
import java.util.AbstractList;
import java.util.List;
import org.apache.commons.lang3.StringUtils;

/**
 * The lines of the failed tests in a message. There may be thousands of tests, so a line is written only when it is shown,
 * and only once.
 */
final class FailureLines extends AbstractList<String> {

  private final List<FailedTest> tests;
  private final List<String> links;
  private final MessageStyle style;
  private final String[] lines;

  FailureLines(List<FailedTest> tests, ReportedLaunch reported, MessageStyle style) {
    this.tests = tests;
    this.links = tests.stream().map(test -> reported.getTestLink(test.path())).toList();
    this.style = style;
    this.lines = new String[tests.size()];
  }

  @Override
  public String get(int index) {
    if (lines[index] == null) {
      lines[index] = style.writeFailure(StringUtils.defaultString(tests.get(index).name()), links.get(index));
    }
    return lines[index];
  }

  @Override
  public int size() {
    return tests.size();
  }
}
