/* Modified: part of reportportal-telegram-reports, based on plugin-telegram 1.1.0 by EPAM Systems. */
package com.epam.reportportal.extension.telegram.launch;

import com.epam.ta.reportportal.entity.enums.StatusEnum;
import com.epam.ta.reportportal.entity.launch.Launch;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.apache.commons.lang3.StringUtils;

/**
 * The numbers of tests in a launch, by the names from the filters and widgets of ReportPortal. Only this class reads them,
 * because the next version of ReportPortal stores them in another place.
 */
public final class LaunchStatistics {

  public static final String TOTAL = "statistics$executions$total";
  public static final String PASSED = "statistics$executions$passed";
  public static final String FAILED = "statistics$executions$failed";
  public static final String SKIPPED = "statistics$executions$skipped";
  public static final String PRODUCT_BUG = "statistics$defects$product_bug$total";
  public static final String SYSTEM_ISSUE = "statistics$defects$system_issue$total";
  public static final String AUTOMATION_BUG = "statistics$defects$automation_bug$total";
  public static final String NO_DEFECT = "statistics$defects$no_defect$total";
  public static final String TO_INVESTIGATE = "statistics$defects$to_investigate$total";

  /**
   * ReportPortal stores a number only when there was such a test. Without it these numbers are zero.
   */
  private static final List<String> USUAL = List.of(TOTAL, PASSED, FAILED, SKIPPED, PRODUCT_BUG, SYSTEM_ISSUE,
      AUTOMATION_BUG, NO_DEFECT, TO_INVESTIGATE);

  private static final String PREFIX = "statistics$";
  private static final String PREFIX_IN_API = "statistics.";
  private static final Set<String> EXECUTIONS = Stream.of(StatusEnum.values()).map(StatusEnum::getExecutionCounterField)
      .filter(StringUtils::isNotEmpty).map((PREFIX + "executions$")::concat).collect(Collectors.toSet());
  private static final Pattern DEFECT_TYPE = Pattern.compile(
      "statistics\\$defects\\$(product_bug|automation_bug|system_issue|no_defect|to_investigate)\\$\\w+");

  private final Map<String, Integer> counts = new LinkedHashMap<>();

  private LaunchStatistics(Launch launch) {
    USUAL.forEach(name -> counts.put(name, 0));
    Stream.ofNullable(launch.getStatistics()).flatMap(Set::stream)
        .map(field -> Map.entry(field.getStatisticsField().getName(), field.getCounter())).sorted(Map.Entry.comparingByKey())
        .forEach(count -> counts.put(count.getKey(), count.getValue()));
  }

  public static LaunchStatistics of(Launch launch) {
    return new LaunchStatistics(launch);
  }

  /**
   * @param key a statistics name, or a path of the API with dots. Any other key stays the same
   */
  static String toName(String key) {
    return key.startsWith(PREFIX_IN_API) ? key.replace('.', '$') : key;
  }

  /**
   * Tells whether ReportPortal could store such a number. If the launch does not have it, the number is zero.
   */
  static boolean mayHave(String name) {
    return EXECUTIONS.contains(name) || DEFECT_TYPE.matcher(name).matches();
  }

  /**
   * @return the usual numbers first, then the others in alphabetical order
   */
  public Map<String, Integer> getCounts() {
    return Collections.unmodifiableMap(counts);
  }

  public int getCount(String name) {
    return counts.getOrDefault(name, 0);
  }
}
