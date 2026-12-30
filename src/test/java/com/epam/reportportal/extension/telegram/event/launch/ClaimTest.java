package com.epam.reportportal.extension.telegram.event.launch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import org.junit.jupiter.api.Test;

class ClaimTest {

  /**
   * A message that waits for Telegram is not reported yet, but nobody may build it again.
   */
  @Test
  void takesOneMessageOfEveryRule() {
    Claim claim = new Claim(5L, null, Set.of(1L));
    claim.expect(Set.of(2L, 3L));
    assertTrue(claim.queue(2L));
    assertFalse(claim.queue(2L));
    assertFalse(claim.queue(1L), "another plugin has sent it");
    assertEquals(Set.of(1L, 2L), claim.getQueued());
    assertEquals(Set.of(1L), claim.getReported());
    assertFalse(claim.isDone());
    claim.report(Set.of(2L));
    claim.report(Set.of(3L));
    assertTrue(claim.isDone());
    assertEquals(Set.of(1L, 2L, 3L), claim.getQueued());
  }
}
