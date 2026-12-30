package com.epam.reportportal.extension.telegram;

import com.epam.reportportal.extension.telegram.comparison.LaunchComparison;
import com.epam.reportportal.extension.telegram.launch.LaunchValues;
import com.epam.reportportal.extension.telegram.launch.ReportedLaunch;
import com.epam.reportportal.extension.telegram.template.MessageStyle;
import com.epam.ta.reportportal.entity.ItemAttribute;
import com.epam.ta.reportportal.entity.enums.LaunchModeEnum;
import com.epam.ta.reportportal.entity.enums.StatusEnum;
import com.epam.ta.reportportal.entity.launch.Launch;
import com.epam.ta.reportportal.entity.statistics.Statistics;
import com.epam.ta.reportportal.entity.statistics.StatisticsField;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Launches as the repository of ReportPortal returns them.
 */
public final class TestLaunches {

  private TestLaunches() {
  }

  /**
   * A failed launch that took 87 minutes. It has no tests and no attributes.
   */
  public static Launch launch(long id) {
    Launch launch = new Launch(id);
    launch.setProjectId(1L);
    launch.setName("Desktop");
    launch.setNumber(35L);
    launch.setMode(LaunchModeEnum.DEFAULT);
    launch.setStatus(StatusEnum.FAILED);
    launch.setStartTime(Instant.parse("2026-12-24T19:50:57Z"));
    launch.setEndTime(Instant.parse("2026-12-24T21:18:03Z"));
    launch.setAttributes(Set.of());
    launch.setStatistics(Set.of());
    return launch;
  }

  /**
   * A rerun in the debug mode with attributes, statistics and a custom defect type.
   */
  public static Launch launchWithValues() {
    Launch launch = launch(8);
    launch.setName("Desktop <1>");
    launch.setRerun(true);
    launch.setMode(LaunchModeEnum.DEBUG);
    launch.setAttributes(new LinkedHashSet<>(List.of(new ItemAttribute("browser", "firefox", false),
        new ItemAttribute("browser", "chrome", false), new ItemAttribute(null, "nightly", false),
        new ItemAttribute("agent", "js", true))));
    launch.setStatistics(statistics(Map.of("executions$total", 15184, "executions$passed", 14838,
        "executions$failed", 346, "defects$product_bug$total", 342, "defects$product_bug$pb_known", 251)));
    return launch;
  }

  /**
   * A launch with several attributes and the given numbers of tests.
   */
  public static Launch launchWithCounts(long number, int total, int passed, int failed, int productBugs, int toInvestigate) {
    Launch launch = launch(number);
    launch.setNumber(number);
    launch.setName("Desktop tests");
    launch.setAttributes(Set.of(new ItemAttribute("branch", "release/10.0.5", false),
        new ItemAttribute("build", "105", false), new ItemAttribute("version", "10.0.5", false),
        new ItemAttribute("minor", "8.10", false), new ItemAttribute("browser", "firefox", false),
        new ItemAttribute("mask", "10*", false), new ItemAttribute("rate", "85", false),
        new ItemAttribute("browser", "chrome", false)));
    launch.setStatistics(statistics(Map.of("executions$total", total, "executions$passed", passed,
        "executions$failed", failed, "defects$product_bug$total", productBugs, "defects$to_investigate$total",
        toInvestigate)));
    return launch;
  }

  /**
   * The values of a launch without a previous one.
   */
  public static LaunchValues values(Launch launch) {
    return values(launch, Optional::empty);
  }

  /**
   * The values without a link, written in the default style.
   */
  public static LaunchValues values(Launch launch, Supplier<Optional<LaunchComparison>> comparison) {
    return new LaunchValues(new ReportedLaunch("docs", launch, ""), comparison, id -> Optional.empty(),
        MessageStyle.DEFAULT);
  }

  public static LaunchValues values(Launch launch, MessageStyle style) {
    return new LaunchValues(new ReportedLaunch("docs", launch, ""), Optional::empty, id -> Optional.empty(), style);
  }

  /**
   * @param counts by the names without {@code statistics$}
   */
  public static Set<Statistics> statistics(Map<String, Integer> counts) {
    return counts.entrySet().stream()
        .map(field -> new Statistics(new StatisticsField("statistics$" + field.getKey()), field.getValue()))
        .collect(Collectors.toSet());
  }
}
