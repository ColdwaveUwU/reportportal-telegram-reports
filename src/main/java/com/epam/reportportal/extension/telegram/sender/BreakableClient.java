package com.epam.reportportal.extension.telegram.sender;

import org.springframework.http.client.ClientHttpRequestFactory;

/**
 * An HTTP client for one request.
 */
interface BreakableClient extends ClientHttpRequestFactory {

  /**
   * Closes the connection in the middle of an answer. Closing the answer itself would first read it to the end, and it may
   * have no end.
   */
  default void breakOff() {
  }
}
