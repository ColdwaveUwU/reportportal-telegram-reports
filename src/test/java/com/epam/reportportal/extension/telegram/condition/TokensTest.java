package com.epam.reportportal.extension.telegram.condition;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class TokensTest {

  private static final Pattern SIGNS = Tokens.anyOf(Stream.of("<", "<="));

  @Test
  void givesPartsWithoutSpacesAround() {
    Tokens tokens = new Tokens("  <=  < x ");
    assertEquals(Optional.of("<="), tokens.take(SIGNS));
    assertEquals(Optional.of("<"), tokens.take(SIGNS));
    assertEquals(Optional.empty(), tokens.take(SIGNS));
    assertEquals("x", tokens.getRest());
  }
}
