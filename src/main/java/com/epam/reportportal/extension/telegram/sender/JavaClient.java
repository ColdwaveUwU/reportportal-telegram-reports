package com.epam.reportportal.extension.telegram.sender;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.time.Duration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

/**
 * The HTTP client of Java. It keeps the connections open for the next requests by itself, although this object is used only
 * once.
 */
class JavaClient extends SimpleClientHttpRequestFactory implements BreakableClient {

  private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
  private static final Duration ANSWER_TIMEOUT = Duration.ofSeconds(30);

  private HttpURLConnection connection;

  JavaClient() {
    setConnectTimeout(CONNECT_TIMEOUT);
    setReadTimeout(ANSWER_TIMEOUT);
  }

  @Override
  protected void prepareConnection(HttpURLConnection opened, String method) throws IOException {
    super.prepareConnection(opened, method);
    connection = opened;
  }

  @Override
  public void breakOff() {
    connection.disconnect();
  }
}
