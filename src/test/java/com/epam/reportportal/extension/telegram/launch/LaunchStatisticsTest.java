package com.epam.reportportal.extension.telegram.launch;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.epam.reportportal.extension.telegram.TestLaunches;
import com.epam.ta.reportportal.entity.launch.Launch;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LaunchStatisticsTest {

  @Test
  void hasZeroForUsualCountsAndOthersAfterThem() {
    Launch launch = TestLaunches.launch(1);
    launch.setStatistics(TestLaunches.statistics(Map.of("executions$total", 5, "defects$product_bug$pb_2", 2,
        "defects$product_bug$pb_1", 1)));
    LaunchStatistics statistics = LaunchStatistics.of(launch);
    assertEquals(5, statistics.getCount(LaunchStatistics.TOTAL));
    assertEquals(0, statistics.getCount(LaunchStatistics.PASSED));
    assertEquals(0, statistics.getCount("statistics$executions$unknown"));
    List<String> names = List.copyOf(statistics.getCounts().keySet());
    assertEquals(LaunchStatistics.TOTAL, names.get(0));
    assertEquals(List.of("statistics$defects$product_bug$pb_1", "statistics$defects$product_bug$pb_2"),
        names.subList(9, 11));

    launch.setStatistics(null);
    assertEquals(9, LaunchStatistics.of(launch).getCounts().size());
  }
}
