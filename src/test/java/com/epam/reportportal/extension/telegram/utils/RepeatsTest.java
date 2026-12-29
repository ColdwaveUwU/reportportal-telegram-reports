package com.epam.reportportal.extension.telegram.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class RepeatsTest {

  @Test
  void growsUpToFiveMinutes() {
    assertEquals(List.of(5L, 10L, 20L, 40L, 80L, 160L, 300L, 300L), IntStream.rangeClosed(1, 8)
        .mapToObj(attempts -> Repeats.findPause(attempts, Duration.ZERO).orElseThrow().toSeconds()).toList());
    assertEquals(Optional.of(Duration.ofMinutes(5)), Repeats.findPause(Integer.MAX_VALUE, Duration.ZERO));
  }

  @Test
  void endsInHalfAnHour() {
    assertEquals(Optional.of(Duration.ofSeconds(5)), Repeats.findPause(1, Duration.ofSeconds(1795)));
    assertEquals(Optional.empty(), Repeats.findPause(1, Duration.ofSeconds(1796)));
    assertEquals(Optional.of(Duration.ofMinutes(30)), Repeats.keepWithinLimit(Duration.ofMinutes(30), Duration.ZERO));
    assertEquals(Optional.empty(), Repeats.keepWithinLimit(Duration.ofMinutes(30), Duration.ofNanos(1)));
  }
}
