package com.epam.reportportal.extension.telegram.template;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.comparison.LaunchComparison;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison.FailedTest;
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
import org.junit.jupiter.api.Test;

class LaunchValuesTest {

  private int comparisons;
  private final LaunchValues values = new LaunchValues("docs", launch(), "https://rp.example/ui/#docs/launches/all/8",
      () -> {
        comparisons++;
        Launch previous = new Launch(5L);
        previous.setNumber(34L);
        previous.setStatistics(Set.of(new Statistics(new StatisticsField("statistics$executions$failed"), 351)));
        return Optional.of(new LaunchComparison(previous, List.of(new FailedTest("a<1>.js", "10.20")), 6));
      });

  @Test
  void takesFieldsOfLaunchByTheirNames() {
    assertEquals("Desktop <1>", values.get("name"));
    assertEquals("Desktop &lt;1&gt;", values.write("name", ""));
    assertEquals(35L, values.get("number"));
    assertEquals("FAILED", values.get("status"));
    assertEquals(Instant.parse("2026-12-24T19:50:57Z"), values.get("startTime"));
    assertEquals("", values.get("description"));
    assertEquals(true, values.get("rerun"));
    assertEquals("DEBUG", values.get("mode"));
    assertNull(values.get("LAUNCH_NAME"));
    assertNull(values.get("class"));
  }

  @Test
  void takesStatisticsByNamesOfFiltersAndPathsOfApi() {
    assertEquals(346, values.get("statistics$executions$failed"));
    assertEquals(342, values.get("statistics$defects$product_bug$total"));
    assertEquals(251, values.get("statistics$defects$product_bug$pb_known"));
    assertEquals(251, values.get("statistics.defects.product_bug.pb_known"));
  }

  @Test
  void tellsZeroFromUnknown() {
    assertEquals(0, values.get("statistics$executions$skipped"));
    assertEquals(0, values.get("statistics$executions$cancelled"));
    assertEquals(0, values.get("previous.statistics$executions$warn"));
    assertEquals(0, values.get("statistics$defects$no_defect$total"));
    assertEquals(0, values.get("statistics$defects$system_issue$si_unused"));
    assertEquals("", values.get("attributes.none"));
    assertNull(values.get("statistics$defects$product_bugs$pb001"));
    assertNull(values.get("statistics$executions$fail"));
  }

  @Test
  void joinsAttributesOfOneKeyAndSkipsSystemOnes() {
    assertEquals("chrome, firefox", values.get("attributes.browser"));
    assertEquals("browser:chrome; browser:firefox; nightly", values.get("attributes"));
    assertEquals("", values.get("attributes.agent"));
  }

  @Test
  void addsWhatApiLacks() {
    assertEquals("97.7%", values.write("passingRate", ""));
    assertEquals("1h 27m", values.write("duration", ""));
    assertEquals("\u274C", values.get("status.icon"));
    assertEquals("docs", values.get("project"));
  }

  @Test
  void comparesOnceAndOnlyWhenAsked() {
    values.get("name");
    assertEquals(0, comparisons);

    assertEquals(1, values.get("newFailures"));
    assertEquals("• <a href=\"https://rp.example/ui/#docs/launches/all/8/10/20/log\">a&lt;1&gt;.js</a>",
        values.write("newFailures.list", ""));
    assertEquals(6, values.get("fixed"));
    assertEquals(1, comparisons);
  }

  @Test
  void hasPreviousLaunchWithAllItsValues() {
    assertEquals(34L, values.get("previous.number"));
    assertEquals("https://rp.example/ui/#docs/launches/all/5", values.get("previous.link"));
    assertEquals(351, values.get("previous.statistics$executions$failed"));
    assertEquals("", values.get("previous.attributes.branch"));
    for (String unknown : List.of("previous.fail", "previous.newFailures", "previous.previous.number", "previous.")) {
      assertNull(values.get(unknown), unknown);
    }

    LaunchValues first = new LaunchValues("docs", launch(), "", Optional::empty);
    assertEquals("", first.get("previous.number"));
    assertEquals("", first.get("newFailures"));
    assertNull(first.get("previous.fail"));
  }

  @Test
  void takesCountThatOnlyOneOfTwoLaunchesHas() {
    Launch previous = new Launch(5L);
    previous.setStatistics(Set.of(new Statistics(new StatisticsField("statistics$executions$of_future"), 3)));
    LaunchValues later = new LaunchValues("docs", launch(), "",
        () -> Optional.of(new LaunchComparison(previous, List.of(), 0)));

    assertEquals(3, later.get("previous.statistics$executions$of_future"));
    assertEquals("3", later.toPlainText().get("previous.statistics$executions$of_future"));
    assertEquals(0, later.get("previous.statistics$executions$failed"));
  }

  @Test
  void namesFormatThatDoesNotSuit() {
    assertEquals("24.12", values.write("startTime", "dd.MM"));
    assertEquals("346", values.write("statistics$executions$failed", "dd.MM"));
    assertEquals(List.of("\"dd.MM\" is no format for \"statistics$executions$failed\""),
        List.copyOf(values.getProblems()));
  }

  @Test
  void listsValuesAsPlainText() {
    Map<String, String> listed = values.toPlainText();

    assertEquals("Desktop <1>", listed.get("name"));
    assertEquals("• a<1>.js", listed.get("newFailures.list"));
    assertTrue(listed.keySet().containsAll(List.of("statistics$executions$total",
        "statistics$defects$product_bug$pb_known", "attributes.browser", "fixed", "previous.number")), listed.toString());
    assertFalse(listed.containsKey("previous.fixed"));
  }

  @Test
  void guessesMisspelledKey() {
    assertSimilar("statistics$executions$failed", "failed");
    assertSimilar("statistics$executions$failed", "statistics$executions$fail");
    assertSimilar("statistics$defects$product_bug$total", "defects.product_bugs");
    assertSimilar("attributes.browser", "browser");
    assertSimilar("attributes.browser", "attribute:browser");
    assertSimilar("name", "launch.name");
    assertSimilar("passingRate", "passRate");
    assertSimilar("previous.statistics$executions$failed", "previous.failed");
    assertSimilar("newFailures", "previous.newFailures");
    assertSimilar("previous.number", "previous.previous.number");
    assertSimilar(null, "weather");
    assertSimilar(null, "xyz");
  }

  private void assertSimilar(String expected, String key) {
    String message = assertThrows(IllegalArgumentException.class, () -> values.getKnown(key)).getMessage();
    assertEquals("there is no value \"" + key + "\"" + (expected == null ? "" : ", did you mean \"" + expected + "\"?"),
        message);
  }

  private static Launch launch() {
    Launch launch = new Launch(8L);
    launch.setName("Desktop <1>");
    launch.setNumber(35L);
    launch.setStatus(StatusEnum.FAILED);
    launch.setRerun(true);
    launch.setMode(LaunchModeEnum.DEBUG);
    launch.setStartTime(Instant.parse("2026-12-24T19:50:57Z"));
    launch.setEndTime(Instant.parse("2026-12-24T21:18:03Z"));
    launch.setAttributes(new LinkedHashSet<>(List.of(new ItemAttribute("browser", "firefox", false),
        new ItemAttribute("browser", "chrome", false), new ItemAttribute(null, "nightly", false),
        new ItemAttribute("agent", "js", true))));
    Set<Statistics> statistics = new LinkedHashSet<>();
    Map.of("statistics$executions$total", 15184, "statistics$executions$passed", 14838, "statistics$executions$failed",
            346, "statistics$defects$product_bug$total", 342, "statistics$defects$product_bug$pb_known", 251)
        .forEach((field, count) -> statistics.add(new Statistics(new StatisticsField(field), count)));
    launch.setStatistics(statistics);
    return launch;
  }
}
