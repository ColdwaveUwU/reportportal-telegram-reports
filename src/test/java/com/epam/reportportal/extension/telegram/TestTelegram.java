package com.epam.reportportal.extension.telegram;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.AbstractClientHttpRequest;
import org.springframework.http.client.ClientHttpRequest;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.ClientHttpResponse;

/**
 * Stands for Telegram without a connection and answers in the thread of the test.
 */
public class TestTelegram implements ClientHttpRequestFactory {

  private final Chats chats;

  public interface Chats {

    /**
     * @throws IOException to imitate a broken connection
     */
    Answer take(URI address, Map<String, Object> message) throws IOException;
  }

  public record Answer(int status, String body) implements ClientHttpResponse {

    @Override
    public HttpStatusCode getStatusCode() {
      return HttpStatusCode.valueOf(status);
    }

    @Override
    public String getStatusText() {
      return "";
    }

    @Override
    public HttpHeaders getHeaders() {
      return new HttpHeaders();
    }

    @Override
    public InputStream getBody() {
      return new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public void close() {
    }
  }

  public TestTelegram(Chats chats) {
    this.chats = chats;
  }

  @Override
  public ClientHttpRequest createRequest(URI address, HttpMethod method) {
    ByteArrayOutputStream body = new ByteArrayOutputStream();
    return new AbstractClientHttpRequest() {
      @Override
      public HttpMethod getMethod() {
        return method;
      }

      @Override
      public URI getURI() {
        return address;
      }

      @Override
      protected OutputStream getBodyInternal(HttpHeaders headers) {
        return body;
      }

      @Override
      protected ClientHttpResponse executeInternal(HttpHeaders headers) throws IOException {
        return chats.take(address, new ObjectMapper().readValue(body.toByteArray(), new TypeReference<>() { }));
      }
    };
  }
}
