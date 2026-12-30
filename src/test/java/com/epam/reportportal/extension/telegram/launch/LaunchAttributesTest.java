package com.epam.reportportal.extension.telegram.launch;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.epam.reportportal.extension.telegram.TestLaunches;
import com.epam.reportportal.extension.telegram.launch.LaunchAttributes.Attribute;
import com.epam.ta.reportportal.entity.ItemAttribute;
import com.epam.ta.reportportal.entity.launch.Launch;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class LaunchAttributesTest {

  @Test
  void hidesThoseOfAgentsFromUser() {
    Launch launch = TestLaunches.launch(1);
    launch.setAttributes(Set.of(new ItemAttribute("os", "linux", false), new ItemAttribute("os", "agent", true),
        new ItemAttribute("jvm", "21", true)));
    assertEquals(List.of(new Attribute("os", "linux")), LaunchAttributes.findVisible(launch));
    assertEquals(List.of("agent", "linux"), LaunchAttributes.findValues(launch, "os"));
    assertEquals(List.of(), LaunchAttributes.findValues(launch, "none"));
    assertEquals(List.of(), LaunchAttributes.findVisible(new Launch()));
    assertEquals(List.of(true, true, false),
        Stream.of("os", "jvm", "none").map(key -> LaunchAttributes.isHidden(launch, key)).toList());
  }
}
