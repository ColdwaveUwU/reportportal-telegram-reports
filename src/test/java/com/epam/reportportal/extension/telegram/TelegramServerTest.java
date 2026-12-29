package com.epam.reportportal.extension.telegram;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

class TelegramServerTest {

  /**
   * A mistake in a test must not look like a connection that Telegram has broken off.
   */
  @Test
  void doesNotHideItsOwnFailure() throws IOException {
    TelegramServer server = new TelegramServer();
    server.answer(request -> {
      throw new IllegalStateException("a mistake in the test");
    });
    assertThrows(ResourceAccessException.class, () -> new RestTemplate().postForEntity(server.getUrl(), "x", String.class));
    assertEquals("a mistake in the test", assertThrows(AssertionError.class, server::close).getCause().getMessage());
  }
}
