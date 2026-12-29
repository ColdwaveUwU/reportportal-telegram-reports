package com.epam.reportportal.extension.telegram.template;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.epam.reportportal.extension.telegram.template.Missing.Kind;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ValueTest {

  /**
   * The value decides itself, not its written form. 1 of 2000 is written as 0.0%, and a test may have any name.
   */
  @Test
  void tellsWhetherItIsNothing() {
    for (Value nothing : List.of(new Text(""), new Text(" 0.0% "), new Text("False"), new Flag(false), new PlainNumber(0L),
        new PlainNumber(0.0), new TestCount(0, 5), new TestList(List.of(), 5), new Percent(0, 2000),
        new Elapsed(Duration.ofMillis(999)), new Missing(Kind.PERCENT))) {
      assertEquals(true, nothing.isNothing(), nothing.toString());
    }
    for (Value something : List.of(new Text("00:10"), new Text(List.of("0", "0")), new Flag(true), new PlainNumber(35L),
        new TestCount(1, 5), new TestList(List.of(""), 5), new TestList(List.of("0"), 5), new Percent(1, 2000),
        new Elapsed(Duration.ofSeconds(1)), new Elapsed(Duration.ofMillis(-1)), new Time(Instant.EPOCH))) {
      assertEquals(false, something.isNothing(), something.toString());
    }
  }

  @Test
  void keepsItsKindWhenLaunchHasNone() {
    Map.of(new Text("a"), Kind.TEXT, new Flag(true), Kind.TEXT, new Time(Instant.EPOCH), Kind.TEXT, new TestCount(1, 2),
            Kind.TESTS, new TestList(List.of(), 2), Kind.TESTS, new Percent(1, 2), Kind.PERCENT, new Elapsed(Duration.ZERO),
            Kind.NUMBER, new PlainNumber(1), Kind.NUMBER, new Missing(Kind.TESTS), Kind.TESTS)
        .forEach((value, kind) -> assertEquals(new Missing(kind), Missing.like(value)));
  }

  @Test
  void refusesFormatItDoesNotHave() {
    for (Value value : List.of(new Flag(true), new PlainNumber(5), new TestCount(5, 5))) {
      assertThrows(RuntimeException.class, () -> ValueFormat.DEFAULT.write(value, "5"), value.toString());
      assertEquals("some", ValueFormat.DEFAULT.write(value, "*=some"));
    }
    assertEquals("", ValueFormat.DEFAULT.write(new Missing(Kind.TESTS), "5"));
    assertEquals("none", ValueFormat.DEFAULT.write(new Missing(Kind.TESTS), "=none|*=some"));
  }
}
