package com.epam.reportportal.extension.telegram.condition;

import static com.epam.reportportal.extension.telegram.TestLaunches.launchWithCounts;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.TestLaunches;
import com.epam.reportportal.extension.telegram.launch.LaunchValues;
import com.epam.reportportal.extension.telegram.template.MessageStyle;
import com.epam.ta.reportportal.entity.launch.Launch;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class ConditionTimesTest {

  private final LaunchValues values = TestLaunches.values(launchWithCounts(35, 200, 170, 30, 24, 6));

  private void assertMet(String condition) {
    assertTrue(Condition.parse(condition).isMet(values), condition);
  }

  private void assertNotMet(String condition) {
    assertFalse(Condition.parse(condition).isMet(values), condition);
  }

  /**
   * This launch has begun in the evening by UTC, and in Moscow the next day has come.
   */
  @Test
  void comparesTimesInZoneOfRule() {
    Launch launch = launchWithCounts(1, 0, 0, 0, 0, 0);
    launch.setStartTime(Instant.parse("2026-12-24T22:50:57Z"));
    Condition today = Condition.parse("{startTime} = 2026-12-25* and {startTime} > 2026-12-25T01:50");
    assertTrue(today.isMet(TestLaunches.values(launch)));
    assertFalse(today.isMet(TestLaunches.values(launch, MessageStyle.of("UTC", "", ""))));
    assertTrue(Condition.parse("{startTime} = 2026-12-25T01:50:57+03:00 and 1 +2 = 3").isMet(TestLaunches.values(launch)),
        "as the message shows it");
  }

  /**
   * The launch has begun on 24 December at 22:50:57 in Moscow.
   */
  @Test
  void comparesTimesAsMoments() {
    assertMet("{startTime} < 2026-12-24T20:00Z and {startTime} > 2026-12-24T20:50+01:00");
    assertMet("{startTime} = 2026-12-24 and {startTime} = 2026-12-24T22:50 and {startTime} = '2026-12-24 22:50:57'");
    assertMet("{startTime} = 2026-12-24T19:50:57+00:00 and 2026-12-24T22:50:57 <= {startTime}");
    assertNotMet("{startTime} > 2026-12-24T22:50:57 or {startTime} != 2026-12-24T22:50:57 or {startTime} = 2026-12-25");
    assertMet("{endTime} > {startTime} and {startTime} = *T22:50* and {startTime}");
    assertNotMet("{startTime} = {name} or {startTime} = *T23*");
    assertMet("{startTime} = 2026 and {startTime} = 2026-12 and {startTime} = 2026-12-24T22 and {startTime} > 2026-12");
    assertNotMet("{startTime} < 2026 or {startTime} = 2027 or {startTime} = 2026-12-24T23 or {startTime} = ''");
    assertMet("{startTime} != '' and {startTime} = 2026-12-24T22:50:57.000 and {startTime} < 2026-12-24T22:50:57.5");
  }

  /**
   * ReportPortal keeps parts of a second, and a message does not show them all the time.
   */
  @Test
  void comparesBordersOfTimes() {
    Launch launch = launchWithCounts(1, 0, 0, 0, 0, 0);
    launch.setStartTime(Instant.parse("2026-12-24T19:51:00.250Z"));
    LaunchValues values = TestLaunches.values(launch);
    assertTrue(Condition.parse("{startTime} <= 2026-12-24T22:51:00").isMet(values));
    assertFalse(Condition.parse("{startTime} > 2026-12-24T22:51:00").isMet(values));
    assertTrue(Condition.parse("{startTime} != 2026-12-24T22:50 and {startTime} = 2026-12-24T22:51").isMet(values));
    assertTrue(Condition.parse("2026-12-24T20:00 < {startTime} and not 2026-12-24T23:00 < {startTime}").isMet(values));
  }

  /**
   * On this day the clocks in Berlin go back, so it has 25 hours.
   */
  @Test
  void knowsLengthOfDayWhenClocksChange() {
    Launch launch = launchWithCounts(1, 0, 0, 0, 0, 0);
    launch.setStartTime(Instant.parse("2026-10-25T22:30:00Z"));
    MessageStyle berlin = MessageStyle.of("Europe/Berlin", "", "");
    assertTrue(Condition.parse("{startTime} = 2026-10-25 and {startTime} < 2026-10-26")
        .isMet(TestLaunches.values(launch, berlin)));
  }

  /**
   * On this night the clocks in Berlin show 02:30 twice. In spring they go from 02:00 to 03:00 at once.
   */
  @Test
  void isEqualToWhatClocksShowWhenTheyChange() {
    MessageStyle berlin = MessageStyle.of("Europe/Berlin", "", "");
    Launch launch = launchWithCounts(1, 0, 0, 0, 0, 0);
    for (String time : List.of("2026-10-25T00:30:00Z", "2026-10-25T01:30:00Z")) {
      launch.setStartTime(Instant.parse(time));
      assertTrue(Condition.parse("{startTime} = 2026-10-25T02:30 and {startTime} = 2026-10-25T02"
          + " and {startTime} != 2026-10-25T03").isMet(TestLaunches.values(launch, berlin)), time);
    }
    launch.setStartTime(Instant.parse("2026-03-29T01:10:00Z"));
    assertTrue(Condition.parse("{startTime} = 2026-03-29T03 and {startTime} != 2026-03-29T02")
        .isMet(TestLaunches.values(launch, berlin)));
  }

  /**
   * The first launch has nothing to compare with: such a time is an empty text.
   */
  @Test
  void comparesTimeThatLaunchDoesNotHave() {
    assertMet("{previous.startTime} != {startTime} and {previous.startTime} = {previous.endTime}");
    assertMet("{previous.startTime} = '' and {previous.startTime} != 2026-12-24 and not {previous.startTime}");
    assertNotMet("{previous.startTime} > 2026-12-24 or {previous.startTime} < 2026-12-24 or {previous.startTime} = 2026");
  }

  @Test
  void comparesTimes() {
    assertMet("{startTime} > 2026-12-24 and {startTime} < 2026-12-25 and {startTime} = 2026-12-24*");
    assertNotMet("{startTime} < 2026-12-24 or {startTime} > 2026-12-24T23:00");
  }

  /**
   * In Santiago this day begins at 01:00, because the clocks go forward at midnight.
   */
  @Test
  void knowsBeginningOfDayWhenClocksChangeAtMidnight() {
    Launch launch = launchWithCounts(1, 0, 0, 0, 0, 0);
    launch.setStartTime(Instant.parse("2026-09-07T03:30:00Z"));
    LaunchValues santiago = TestLaunches.values(launch, MessageStyle.of("America/Santiago", "", ""));
    assertTrue(Condition.parse("{startTime} = 2026-09-07 and {startTime} != 2026-09-06").isMet(santiago));
  }
}
