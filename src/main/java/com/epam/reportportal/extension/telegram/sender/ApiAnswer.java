package com.epam.reportportal.extension.telegram.sender;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.MissingNode;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpResponse;

/**
 * An answer of the Bot API, or of another server in its place.
 *
 * @param text the received part of the answer
 * @param end  the error that broke the answer off, empty when it is complete
 */
record ApiAnswer(HttpStatusCode status, String text, Optional<IOException> end) {

  /**
   * An answer of Telegram repeats the message with all its links and is much shorter. Only a broken or a hostile server
   * sends more, and it must not take the memory of ReportPortal.
   */
  static final int LIMIT = 1024 * 1024;

  private static final Pattern ACCEPTED = Pattern.compile("\"ok\"\\s*:\\s*true");
  private static final int BUFFER = 8192;
  private static final ObjectMapper JSON = new ObjectMapper();

  /**
   * The name of the class is told to the user.
   */
  private static class TooLongAnswerException extends IOException {

  }

  /**
   * The HTTP client of Java gives no text for the status 401, so the text may be empty.
   *
   * @param breakOff closes the connection when the answer is too long
   */
  static ApiAnswer read(ClientHttpResponse response, Runnable breakOff) throws IOException {
    ByteArrayOutputStream body = new ByteArrayOutputStream();
    IOException end = null;
    try {
      copy(response.getBody(), body);
      if (body.size() > LIMIT) {
        end = new TooLongAnswerException();
      } else if (body.size() < response.getHeaders().getContentLength()) {
        end = new EOFException();
      }
    } catch (IOException e) {
      end = e;
    }
    ApiAnswer answer = new ApiAnswer(response.getStatusCode(), body.toString(findCharset(response)),
        Optional.ofNullable(end));
    if (body.size() > LIMIT) {
      breakOff.run();
    }
    return answer;
  }

  /**
   * Stops soon after the limit.
   */
  private static void copy(InputStream input, ByteArrayOutputStream output) throws IOException {
    byte[] part = new byte[BUFFER];
    for (int size = input.read(part); size >= 0; size = input.read(part)) {
      output.write(part, 0, size);
      if (output.size() > LIMIT) {
        return;
      }
    }
  }

  private static Charset findCharset(ClientHttpResponse response) {
    try {
      return Optional.ofNullable(response.getHeaders().getContentType()).map(MediaType::getCharset)
          .orElse(StandardCharsets.UTF_8);
    } catch (InvalidMediaTypeException e) {
      return StandardCharsets.UTF_8;
    }
  }

  /**
   * Looks for {@code "ok": true}, because the HTTP status is not enough. A redirect or a page of a proxy is not an HTTP
   * error, but the message is not sent.
   */
  boolean isAccepted() {
    return !status.isError() && ACCEPTED.matcher(text).find();
  }

  /**
   * @return a missing node when the answer is not JSON
   */
  JsonNode readJson() {
    try {
      return JSON.readTree(text);
    } catch (JsonProcessingException e) {
      return MissingNode.getInstance();
    }
  }
}
