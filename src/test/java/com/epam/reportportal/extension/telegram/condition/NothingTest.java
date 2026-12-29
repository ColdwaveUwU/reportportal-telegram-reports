package com.epam.reportportal.extension.telegram.condition;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.epam.reportportal.extension.telegram.TestLaunches;
import com.epam.reportportal.extension.telegram.launch.LaunchValues;
import com.epam.reportportal.extension.telegram.launch.ValueWriter;
import com.epam.reportportal.extension.telegram.template.MessageRenderer;
import com.epam.ta.reportportal.entity.ItemAttribute;
import com.epam.ta.reportportal.entity.launch.Launch;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Checks that templates and conditions agree on what counts as nothing.
 */
class NothingTest {

  private final Launch launch = TestLaunches.launch(8);

  @Test
  void isEmptyZeroOrFalse() {
    for (String nothing : List.of("", " ", "0", "0.0", "0%", "false", "False", "FALSE",
        "\u2003", "\t\u2003 ", " 0 ", "\u2003false")) {
      launch.setAttributes(Set.of(new ItemAttribute("value", nothing, false)));
      assertNothing(true, "attributes.value");
    }
    for (String something : List.of("1", "00:10", "0.01", "no", "falsehood", "-", "10%")) {
      launch.setAttributes(Set.of(new ItemAttribute("value", something, false)));
      assertNothing(false, "attributes.value");
    }
    assertNothing(true, "rerun");
    assertNothing(true, "description");
    assertNothing(true, "statistics$executions$failed");
    assertNothing(true, "previous.number");
  }

  @Test
  void isDurationOfNoSeconds() {
    assertNothing(false, "duration");
    for (Duration duration : List.of(Duration.ZERO, Duration.ofMillis(999))) {
      launch.setEndTime(launch.getStartTime().plus(duration));
      assertNothing(true, "duration");
    }
    launch.setEndTime(launch.getStartTime().plusSeconds(1));
    assertNothing(false, "duration");
  }

  private void assertNothing(boolean isNothing, String key) {
    LaunchValues values = TestLaunches.values(launch);
    ValueWriter writer = new ValueWriter(values);
    String what = key + ": " + writer.write(key, "");
    assertEquals(isNothing, MessageRenderer.render("it is {" + key + "?}", writer).isEmpty(), what);
    assertEquals(isNothing, Condition.parse("not {" + key + "}").isMet(values), what);
  }
}
