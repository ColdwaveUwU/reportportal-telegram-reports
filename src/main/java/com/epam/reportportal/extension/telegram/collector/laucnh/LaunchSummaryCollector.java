package com.epam.reportportal.extension.telegram.collector.laucnh;

import static com.epam.reportportal.extension.telegram.utils.MessageRenderer.ATTRIBUTE_PREFIX;
import static java.util.Optional.ofNullable;

import com.epam.reportportal.extension.telegram.collector.PropertyCollector;
import com.epam.reportportal.extension.telegram.model.enums.template.StatisticTemplateProperty;
import com.epam.reportportal.extension.telegram.model.template.TextProperty;
import com.epam.ta.reportportal.entity.enums.StatusEnum;
import com.epam.ta.reportportal.entity.launch.Launch;
import java.time.Duration;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Collects the short names a custom template is written with: the counts, the pass rate, the status, the duration,
 * every attribute by its key and every statistics field by its own name, custom defect types included.
 */
public class LaunchSummaryCollector implements PropertyCollector<Launch, TextProperty> {

  private static final Map<String, StatisticTemplateProperty> COUNTS = Map.of(
      "TOTAL", StatisticTemplateProperty.STATISTIC_EXECUTION_TOTAL,
      "PASSED", StatisticTemplateProperty.STATISTIC_EXECUTION_PASSED,
      "FAILED", StatisticTemplateProperty.STATISTIC_EXECUTION_FAILED,
      "SKIPPED", StatisticTemplateProperty.STATISTIC_EXECUTION_SKIPPED,
      "PRODUCT_BUG", StatisticTemplateProperty.STATISTIC_DEFECTS_PRODUCT_BUG,
      "AUTOMATION_BUG", StatisticTemplateProperty.STATISTIC_DEFECTS_AUTOMATION_BUG,
      "SYSTEM_ISSUE", StatisticTemplateProperty.STATISTIC_DEFECTS_SYSTEM_ISSUE,
      "NO_DEFECT", StatisticTemplateProperty.STATISTIC_DEFECTS_NO_DEFECT,
      "TO_INVESTIGATE", StatisticTemplateProperty.STATISTIC_DEFECTS_TO_INVESTIGATE);

  @Override
  public Map<TextProperty, String> collect(Launch launch) {
    Map<String, Integer> statistics = new HashMap<>();
    ofNullable(launch.getStatistics()).ifPresent(fields -> fields.forEach(
        field -> statistics.put(field.getStatisticsField().getName(), field.getCounter())));

    Map<TextProperty, String> values = new HashMap<>();
    statistics.forEach((name, count) -> values.put(new TextProperty(name), String.valueOf(count)));
    COUNTS.forEach((name, field) -> values.put(new TextProperty(name),
        String.valueOf(statistics.getOrDefault(field.getName(), 0))));
    values.put(new TextProperty("PASS_RATE"), passRate(statistics));
    values.put(new TextProperty("LAUNCH_STATUS"),
        ofNullable(launch.getStatus()).map(StatusEnum::name).orElse(""));
    values.put(new TextProperty("STATUS_ICON"), statusIcon(launch.getStatus()));
    values.put(new TextProperty("LAUNCH_DURATION"), duration(launch));
    collectAttributes(launch, values);
    return values;
  }

  private void collectAttributes(Launch launch, Map<TextProperty, String> values) {
    ofNullable(launch.getAttributes()).ifPresent(attributes -> attributes.stream()
        .filter(attribute -> !Boolean.TRUE.equals(attribute.isSystem()) && attribute.getKey() != null)
        .sorted((a, b) -> a.getValue().compareTo(b.getValue()))
        .forEach(attribute -> values.merge(new TextProperty(ATTRIBUTE_PREFIX + attribute.getKey()),
            attribute.getValue(), (first, second) -> first + ", " + second)));
  }

  private String passRate(Map<String, Integer> statistics) {
    int total = statistics.getOrDefault(StatisticTemplateProperty.STATISTIC_EXECUTION_TOTAL.getName(), 0);
    int passed = statistics.getOrDefault(StatisticTemplateProperty.STATISTIC_EXECUTION_PASSED.getName(), 0);
    return total == 0 ? "" : String.format(Locale.ROOT, "%.1f%%", Math.floor(passed * 1000.0 / total) / 10);
  }

  private String statusIcon(StatusEnum status) {
    if (status == StatusEnum.PASSED) {
      return "\u2705";
    }
    return status == StatusEnum.FAILED ? "\u274C" : "\u26A0\uFE0F";
  }

  private String duration(Launch launch) {
    if (launch.getStartTime() == null || launch.getEndTime() == null) {
      return "";
    }
    Duration duration = Duration.between(launch.getStartTime(), launch.getEndTime());
    if (duration.toHours() > 0) {
      return duration.toHours() + "h " + duration.toMinutesPart() + "m";
    }
    return duration.toMinutes() > 0 ? duration.toMinutes() + "m " + duration.toSecondsPart() + "s"
        : duration.toSeconds() + "s";
  }
}
