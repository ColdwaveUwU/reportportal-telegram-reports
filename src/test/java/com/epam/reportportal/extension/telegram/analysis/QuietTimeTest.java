package com.epam.reportportal.extension.telegram.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class QuietTimeTest {

  private final QuietTime quietTime = new QuietTime(seconds(100));

  @Test
  void countsFromFirstLookWhileMarksAreSame() {
    assertQuiet(0, "a", 115);
    assertQuiet(15, "a", 130);
    assertQuiet(45, "a", 160);
  }

  @Test
  void startsAnewWhenMarksChange() {
    assertQuiet(0, "a", 115);
    assertQuiet(15, "a", 130);
    assertQuiet(0, "b", 145);
    assertQuiet(15, "b", 160);
    assertQuiet(0, "a", 175);
  }

  @Test
  void leavesOutTimeMarksCannotBeReadIn() {
    assertQuiet(0, "a", 115);
    assertQuiet(15, "a", 130);
    quietTime.leaveOut(seconds(145));
    quietTime.leaveOut(seconds(700));
    assertQuiet(30, "a", 715);
    quietTime.leaveOut(seconds(730));
    assertQuiet(0, "b", 745);
  }

  @Test
  void startsWithFirstLookThatSucceeds() {
    quietTime.leaveOut(seconds(115));
    assertQuiet(0, "a", 130);
    assertQuiet(15, "a", 145);
  }

  private void assertQuiet(long expected, String marks, long now) {
    assertEquals(Duration.ofSeconds(expected), quietTime.add(marks, seconds(now)));
  }

  private static long seconds(long count) {
    return Duration.ofSeconds(count).toNanos();
  }
}
