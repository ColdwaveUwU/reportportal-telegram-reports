/*
 * Copyright 2024 EPAM Systems
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
/*
 * Modified: part of reportportal-telegram-reports, based on plugin-telegram 1.1.0 by EPAM Systems.
 */
package com.epam.reportportal.extension.telegram.rule;

import static com.epam.reportportal.extension.telegram.launch.LaunchStatistics.AUTOMATION_BUG;
import static com.epam.reportportal.extension.telegram.launch.LaunchStatistics.PRODUCT_BUG;
import static com.epam.reportportal.extension.telegram.launch.LaunchStatistics.SYSTEM_ISSUE;
import static com.epam.reportportal.extension.telegram.launch.LaunchStatistics.TOTAL;
import static com.epam.reportportal.extension.telegram.launch.LaunchStatistics.TO_INVESTIGATE;

import com.epam.reportportal.extension.telegram.launch.LaunchStatistics;
import com.epam.ta.reportportal.dao.TestItemRepository;
import com.epam.ta.reportportal.entity.enums.SendCase;
import com.epam.ta.reportportal.entity.launch.Launch;

/**
 * Checks the "In case" setting of ReportPortal: for which launches a rule sends. A rule with a condition of its own ignores
 * this setting.
 *
 * @author <a href="mailto:andrei_piankouski@epam.com">Andrei Piankouski</a>
 */
public class SendCases {

  private final TestItemRepository testItemRepository;

  public SendCases(TestItemRepository testItemRepository) {
    this.testItemRepository = testItemRepository;
  }

  /**
   * @return true also for a rule with a condition: the condition is checked later, together with the message
   */
  public boolean isMet(TelegramRule rule, Launch launch) {
    return !rule.getSettings().autoReport().condition().isEmpty() || isMet(rule.getSendCase(), launch);
  }

  private boolean isMet(SendCase choice, Launch launch) {
    return switch (choice) {
      case ALWAYS -> true;
      case FAILED -> testItemRepository.hasItemsWithIssueByLaunch(launch.getId());
      case TO_INVESTIGATE -> LaunchStatistics.of(launch).getCount(TO_INVESTIGATE) > 0;
      case MORE_10 -> getShareOfDefects(launch) > 0.1;
      case MORE_20 -> getShareOfDefects(launch) > 0.2;
      case MORE_50 -> getShareOfDefects(launch) > 0.5;
      default -> false;
    };
  }

  private static double getShareOfDefects(Launch launch) {
    LaunchStatistics counts = LaunchStatistics.of(launch);
    double defects = counts.getCount(TO_INVESTIGATE) + counts.getCount(PRODUCT_BUG) + counts.getCount(SYSTEM_ISSUE)
        + counts.getCount(AUTOMATION_BUG);
    int total = counts.getCount(TOTAL);
    return total == 0 ? 0 : defects / total;
  }
}
