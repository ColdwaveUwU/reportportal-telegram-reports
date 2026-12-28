/* Modified: part of reportportal-telegram-reports, based on plugin-telegram 1.1.0 by EPAM Systems. */
package com.epam.reportportal.extension.telegram.model.enums.template;

public enum StatisticTemplateProperty {

  STATISTIC_EXECUTION_TOTAL("statistics$executions$total"),
  STATISTIC_EXECUTION_PASSED("statistics$executions$passed"),
  STATISTIC_EXECUTION_FAILED("statistics$executions$failed"),
  STATISTIC_EXECUTION_SKIPPED("statistics$executions$skipped"),
  STATISTIC_DEFECTS_PRODUCT_BUG("statistics$defects$product_bug$total"),
  STATISTIC_DEFECTS_SYSTEM_ISSUE ("statistics$defects$system_issue$total"),
  STATISTIC_DEFECTS_AUTOMATION_BUG("statistics$defects$automation_bug$total"),
  STATISTIC_DEFECTS_NO_DEFECT("statistics$defects$no_defect$total"),
  STATISTIC_DEFECTS_TO_INVESTIGATE("statistics$defects$to_investigate$total");

  private final String statisticField;

  StatisticTemplateProperty(String statisticField) {
    this.statisticField = statisticField;
  }

  public String getName() {
    return statisticField;
  }
}
