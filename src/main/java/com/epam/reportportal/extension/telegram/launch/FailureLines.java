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
  private final ReportedLaunch reported;
  private final MessageStyle style;
  private final String[] lines;
  private final WorkLimit work;

  /**
   * @param work is checked for every line: a rule has a template for it, and there are thousands of lines
   */
  FailureLines(List<FailedTest> tests, ReportedLaunch reported, MessageStyle style, WorkLimit work) {
    this.tests = tests;
    this.reported = reported;
    this.style = style;
    this.lines = new String[tests.size()];
    this.work = work;
  }

  @Override
  public String get(int index) {
    if (lines[index] == null) {
      work.check();
      FailedTest test = tests.get(index);
      lines[index] = style.writeFailure(StringUtils.defaultString(test.name()), reported.getTestLink(test.path()));
    }
    return lines[index];
  }

  @Override
  public int size() {
    return tests.size();
  }
}
