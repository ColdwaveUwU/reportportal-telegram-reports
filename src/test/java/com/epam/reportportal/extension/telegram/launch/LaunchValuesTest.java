package com.epam.reportportal.extension.telegram.launch;

import static com.epam.reportportal.extension.telegram.TestLaunches.launchWithValues;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.TestLaunches;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison.FailedTest;
import com.epam.reportportal.extension.telegram.condition.Condition;
import com.epam.reportportal.extension.telegram.template.Flag;
import com.epam.reportportal.extension.telegram.template.MessageStyle;
import com.epam.reportportal.extension.telegram.template.Missing;
import com.epam.reportportal.extension.telegram.template.Missing.Kind;
import com.epam.reportportal.extension.telegram.template.MistakeException;
import com.epam.reportportal.extension.telegram.template.PlainNumber;
import com.epam.reportportal.extension.telegram.template.TestCount;
import com.epam.reportportal.extension.telegram.template.TestList;
import com.epam.reportportal.extension.telegram.template.Text;
import com.epam.reportportal.extension.telegram.template.Time;
import com.epam.ta.reportportal.entity.enums.StatusEnum;
import com.epam.ta.reportportal.entity.launch.Launch;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

class LaunchValuesTest {

  private int comparisons;
  private final LaunchValues values = new LaunchValues(
      new ReportedLaunch("docs", launchWithValues(), "https://rp.example/ui/#docs/launches/all/8"),
      () -> {
        comparisons++;
        Launch previous = new Launch(5L);
        previous.setNumber(34L);
        previous.setStatistics(TestLaunches.statistics(Map.of("executions$failed", 351)));
        return Optional.of(new LaunchComparison(previous, List.of(new FailedTest("a<1>.js", "10.20")), 6));
      }, id -> Optional.of("user" + id), MessageStyle.DEFAULT);

  @Test
  void namesOwnerAsReportPortal() {
    Launch launch = launchWithValues();
    assertEquals("deleted_user", get(values, "owner"));
    launch.setUserId(7L);
    Launch previous = new Launch(5L);
    previous.setUserId(8L);
    LaunchValues owned = values(launch, () -> Optional.of(new LaunchComparison(previous, List.of(), 0)),
        MessageStyle.DEFAULT);
    assertEquals("user7", get(owned, "owner"));
    assertEquals("user8", get(owned, "previous.owner"));
    assertEquals("user7", new ValueWriter(owned).toPlainText().get("owner"));
    assertTrue(Condition.parse("{owner} = user7 and {previous.owner} = user8").isMet(owned));
    assertEquals("deleted_user", get(TestLaunches.values(launch), "owner"));
    assertEquals("", get(values(new Launch(), Optional::empty, MessageStyle.DEFAULT), "owner"));
  }

  private static LaunchValues values(Launch launch, Supplier<Optional<LaunchComparison>> comparison, MessageStyle style) {
    return new LaunchValues(new ReportedLaunch("docs", launch, ""), comparison, id -> Optional.of("user" + id), style);
  }

  @Test
  void takesFieldsOfLaunchByTheirNames() {
    assertEquals("Desktop <1>", get(values, "name"));
    assertEquals("Desktop &lt;1&gt;", write("name"));
    assertEquals(35L, get(values, "number"));
    assertEquals("FAILED", get(values, "status"));
    assertEquals(Instant.parse("2026-12-24T19:50:57Z"), get(values, "startTime"));
    assertEquals("", get(values, "description"));
    assertEquals(true, get(values, "rerun"));
    assertEquals("DEBUG", get(values, "mode"));
    assertNull(get(values, "LAUNCH_NAME"));
    assertNull(get(values, "class"));
    assertNull(get(values, "projectId"));
  }

  @Test
  void takesStatisticsByNamesOfFiltersAndPathsOfApi() {
    assertEquals(346, get(values, "statistics$executions$failed"));
    assertEquals(342, get(values, "statistics$defects$product_bug$total"));
    assertEquals(251, get(values, "statistics$defects$product_bug$pb_known"));
    assertEquals(251, get(values, "statistics.defects.product_bug.pb_known"));
  }

  @Test
  void tellsZeroFromUnknown() {
    assertEquals(0, get(values, "statistics$executions$skipped"));
    assertEquals(0, get(values, "statistics$executions$cancelled"));
    assertEquals(0, get(values, "previous.statistics$executions$warn"));
    assertEquals(0, get(values, "statistics$defects$no_defect$total"));
    assertEquals(0, get(values, "statistics$defects$system_issue$si_unused"));
    assertEquals("", get(values, "attributes.none"));
    assertNull(get(values, "statistics$defects$product_bugs$pb001"));
    assertNull(get(values, "statistics$executions$fail"));
    assertNull(get(values, "statistics$defects$product_bug$pb001$total"));
  }

  @Test
  void joinsAttributesOfOneKeyAndSkipsSystemOnes() {
    assertEquals("chrome, firefox", get(values, "attributes.browser"));
    assertEquals("browser:chrome; browser:firefox; nightly", get(values, "attributes"));
    assertEquals("", get(values, "attributes.agent"));
  }

  @Test
  void addsWhatApiLacks() {
    assertEquals("97.7%", write("passingRate"));
    assertEquals("1h 27m", write("duration"));
    assertEquals("\u274C", get(values, "status.icon"));
    assertEquals("docs", get(values, "project"));
  }

  @Test
  void comparesOnceAndOnlyWhenAsked() {
    get(values, "name");
    assertNull(get(values, "previous.newFailures"));
    assertNull(get(values, "previous.previous.number"));
    assertEquals(0, comparisons);

    assertEquals(1, get(values, "newFailures"));
    assertEquals("• <a href=\"https://rp.example/ui/#docs/launches/all/8/10/20/log\">a&lt;1&gt;.js</a>",
        write("newFailures.list"));
    assertEquals(6, get(values, "fixed"));
    assertEquals(Optional.of(new TestCount(1, 15184)), values.find("newFailures"));
    assertEquals(Optional.of(new TestCount(6, 15184)), values.find("fixed"));
    assertEquals(1, comparisons);
  }

  @Test
  void hasPreviousLaunchWithAllItsValues() {
    assertEquals(34L, get(values, "previous.number"));
    assertEquals("https://rp.example/ui/#docs/launches/all/5", get(values, "previous.link"));
    assertEquals(351, get(values, "previous.statistics$executions$failed"));
    assertEquals("", get(values, "previous.attributes.branch"));
    for (String unknown : List.of("previous.fail", "previous.newFailures", "previous.previous.number", "previous.")) {
      assertNull(get(values, unknown), unknown);
    }

    LaunchValues first = TestLaunches.values(launchWithValues());
    assertEquals("", get(first, "previous.number"));
    assertEquals("", get(first, "newFailures"));
    assertNull(get(first, "previous.fail"));
  }

  @Test
  void takesCountThatOnlyOneOfTwoLaunchesHas() {
    Launch previous = new Launch(5L);
    previous.setStatistics(TestLaunches.statistics(Map.of("executions$of_future", 3)));
    LaunchValues later = TestLaunches.values(launchWithValues(),
        () -> Optional.of(new LaunchComparison(previous, List.of(), 0)));

    assertEquals(3, get(later, "previous.statistics$executions$of_future"));
    assertEquals("3", new ValueWriter(later).toPlainText()
        .get("previous.statistics$executions$of_future"));
    assertEquals(0, get(later, "previous.statistics$executions$failed"));
  }

  /**
   * When only one launch has a number, it is zero in the other one. Without a previous launch there is no number at all.
   */
  @Test
  void hasZeroForCountPreviousLaunchLacks() {
    Launch launch = launchWithValues();
    launch.setStatistics(TestLaunches.statistics(Map.of("executions$of_future", 3)));
    LaunchValues later = values(launch, () -> Optional.of(new LaunchComparison(new Launch(5L), List.of(), 0)),
        MessageStyle.DEFAULT);
    assertEquals(0, get(later, "previous.statistics$executions$of_future"));
    assertEquals("", get(later, "previous.attributes.browser"));
    assertEquals("", get(values(launch, Optional::empty, MessageStyle.DEFAULT), "previous.statistics$executions$of_future"));
  }

  @Test
  void knowsKindOfMissingValue() {
    Launch previous = new Launch(5L);
    previous.setStatistics(TestLaunches.statistics(Map.of("executions$total", 7)));
    Launch launch = new Launch(8L);
    launch.setStatistics(TestLaunches.statistics(Map.of("executions$of_future", 3)));
    LaunchValues compared = TestLaunches.values(launch, () -> Optional.of(new LaunchComparison(previous, List.of(), 0)));
    assertEquals(Optional.of(new TestCount(0, 7)), compared.find("previous.statistics$executions$of_future"));
    Map.of("number", Kind.NUMBER, "duration", Kind.NUMBER, "approximateDuration", Kind.NUMBER, "passingRate", Kind.PERCENT,
            "description", Kind.TEXT, "startTime", Kind.TIME, "attributes.none", Kind.TEXT)
        .forEach((key, kind) -> assertEquals(Optional.of(new Missing(kind)), compared.find(key), key));
    Map.of("newFailures", Kind.TESTS, "newFailures.list", Kind.TESTS, "fixed", Kind.TESTS, "previous.number", Kind.NUMBER)
        .forEach((key, kind) -> assertEquals(Optional.of(new Missing(kind)), TestLaunches.values(launch).find(key), key));
  }

  /**
   * The event of ReportPortal may have no link.
   */
  @Test
  void hasEmptyLinkInPlaceOfNone() {
    LaunchValues none = new LaunchValues(new ReportedLaunch("docs", launchWithValues(), null), Optional::empty,
        id -> Optional.empty(), MessageStyle.DEFAULT);
    assertEquals("", get(none, "link"));
  }

  @Test
  void asksForOwnerOnce() {
    List<Long> asked = new ArrayList<>();
    Launch launch = launchWithValues();
    launch.setUserId(7L);
    LaunchValues owned = new LaunchValues(new ReportedLaunch("docs", launch, ""), Optional::empty, id -> {
      asked.add(id);
      return Optional.of("user" + id);
    }, MessageStyle.DEFAULT);
    get(owned, "name");
    assertEquals(List.of(), asked);
    get(owned, "owner");
    get(owned, "owner");
    assertEquals(List.of(7L), asked);
  }

  @Test
  void hasNoLinksWithoutAddressOfReportPortal() {
    LaunchValues compared = TestLaunches.values(launchWithValues(),
        () -> Optional.of(new LaunchComparison(new Launch(5L), List.of(new FailedTest(null, "1.2")), 0)));
    assertEquals("", get(compared, "link"));
    assertEquals("", get(compared, "previous.link"));
    assertEquals(Optional.of(new TestList(List.of("• "), 15184)), compared.find("newFailures.list"));
  }

  @Test
  void hasIconOfStatus() {
    Map.of(StatusEnum.PASSED, "\u2705", StatusEnum.FAILED, "\u274C", StatusEnum.STOPPED, "\u26A0\uFE0F")
        .forEach((status, icon) -> {
          Launch launch = launchWithValues();
          launch.setStatus(status);
          assertEquals(icon, get(values(launch, Optional::empty, MessageStyle.DEFAULT), "status.icon"));
        });
  }

  /**
   * The address comes from the request that has finished the launch, and every failed test repeats it.
   */
  @Test
  void takesNoHugeAddress() {
    assertEquals("a".repeat(2048), new ReportedLaunch("docs", launchWithValues(), "a".repeat(2048)).link());
    assertEquals("", new ReportedLaunch("docs", launchWithValues(), "a".repeat(2049)).link());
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
    String message = assertThrows(MistakeException.class, () -> values.getKnown(key)).getMessage();
    assertEquals("there is no value \"" + key + "\"" + (expected == null ? "" : ", did you mean \"" + expected + "\"?"),
        message);
  }

  private String write(String key) {
    return new ValueWriter(values).write(key, "").orElseThrow();
  }

  /**
   * @return the content of the value, an empty text for a missing value, null for an unknown key
   */
  private static Object get(LaunchValues values, String key) {
    return values.find(key).map(value -> switch (value) {
      case Text text -> text.whole();
      case Flag flag -> flag.isOn();
      case Time time -> time.moment();
      case PlainNumber number -> number.number();
      case TestCount count -> count.count();
      case Missing missing -> "";
      default -> value;
    }).orElse(null);
  }
}
