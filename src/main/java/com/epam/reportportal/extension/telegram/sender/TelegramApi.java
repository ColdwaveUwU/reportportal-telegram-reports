package com.epam.reportportal.extension.telegram.sender;

import com.epam.reportportal.extension.telegram.rule.RuleSettings.Address;
import com.epam.reportportal.extension.telegram.sender.Failure.Kind;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.MissingNode;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.UnknownHostException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import javax.net.ssl.SSLHandshakeException;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequest;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

/**
 * Calls the {@code sendMessage} method of the Bot API.
 *
 * <p>The address of a request contains the bot token, so neither the plugin nor Spring may log it. That is why the class
 * does not use {@code RestTemplate}, which logs the address at DEBUG, or the address parser of Spring, which logs it at
 * TRACE. Java itself logs the address when the whole server logs at DEBUG. The plugin cannot prevent this.
 */
public class TelegramApi {

  private static final Pattern ACCEPTED = Pattern.compile("\"ok\"\\s*:\\s*true");
  private static final Pattern ENCODED_TWICE = Pattern.compile("%25(?=[0-9a-fA-F]{2})");
  private static final int REASON_LENGTH = 500;
  private static final int UNAUTHORIZED = 401;
  private static final int TOO_MANY_REQUESTS = 429;
  private static final int GATEWAY_TIMEOUT = 504;
  private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
  private static final Duration ANSWER_TIMEOUT = Duration.ofSeconds(30);
  private static final ObjectMapper JSON = new ObjectMapper();

  /**
   * The answer of the server.
   *
   * @param text the received part of the answer
   * @param end  the error that broke the answer off, empty when it is complete
   */
  private record Answer(HttpStatusCode status, String text, Optional<IOException> end) {

    /**
     * Looks for {@code "ok": true}, because the HTTP status is not enough. A redirect or a page of a proxy is not an HTTP
     * error, but the message is not sent.
     */
    private boolean isAccepted() {
      return !status.isError() && ACCEPTED.matcher(text).find();
    }
  }

  private final MappingJackson2HttpMessageConverter writer = new MappingJackson2HttpMessageConverter();
  private final ClientHttpRequestFactory client;
  private final String url;

  /**
   * @param url the address of the Bot API: Telegram, a proxy or your own server
   */
  public TelegramApi(String url) {
    this(createClient(), url);
  }

  public TelegramApi(ClientHttpRequestFactory client, String url) {
    this.client = client;
    this.url = encode(url);
  }

  private static ClientHttpRequestFactory createClient() {
    SimpleClientHttpRequestFactory client = new SimpleClientHttpRequestFactory();
    client.setConnectTimeout(CONNECT_TIMEOUT);
    client.setReadTimeout(ANSWER_TIMEOUT);
    return client;
  }

  /**
   * Encodes the characters that an address must not have and keeps the ones that are already encoded. An address that cannot
   * be parsed stays as it is. Then the plugin still starts, and the log explains why messages are not sent.
   */
  private static String encode(String url) {
    try {
      String encoded = UriComponentsBuilder.fromUriString(url).build().encode().toUriString();
      return StringUtils.stripEnd(ENCODED_TWICE.matcher(encoded).replaceAll("%"), "/");
    } catch (IllegalArgumentException e) {
      return url;
    }
  }

  /**
   * @param options additional fields of the method
   * @return the id of the message in the chat, 0 when the answer does not contain it
   */
  public long sendMessage(Address address, String message, Map<String, Object> options) throws NotSentException {
    Map<String, Object> body = new LinkedHashMap<>(options);
    body.putAll(Map.of("chat_id", address.chat(), "text", message, "parse_mode", "HTML"));
    Answer answer;
    try (ClientHttpResponse response = post(createUri(address.token()), body)) {
      answer = read(response);
    } catch (IOException e) {
      throw new NotSentException(explain(e));
    } catch (RuntimeException e) {
      throw new NotSentException(Failure.ofFinal(e.getClass().getSimpleName()));
    }
    if (!answer.isAccepted()) {
      throw new NotSentException(explain(answer, address.token()));
    }
    return readJson(answer.text()).path("result").path("message_id").asLong();
  }

  /**
   * Sends a reply to another message of the same chat. If that message is deleted, the reply comes as an ordinary message.
   *
   * @return as {@link #sendMessage}
   */
  public long sendReply(long repliedId, Address address, String message, Map<String, Object> options)
      throws NotSentException {
    Map<String, Object> all = new LinkedHashMap<>(options);
    all.put("reply_parameters", Map.of("message_id", repliedId, "allow_sending_without_reply", true));
    return sendMessage(address, message, all);
  }

  /**
   * Encodes the token: a mistyped token may contain spaces and other characters that an address must not have.
   */
  private URI createUri(String token) {
    return URI.create(url + "/bot" + UriUtils.encodePath(token, StandardCharsets.UTF_8) + "/sendMessage");
  }

  private ClientHttpResponse post(URI address, Map<String, Object> body) throws IOException {
    ClientHttpRequest request = client.createRequest(address, HttpMethod.POST);
    request.getHeaders().setAccept(List.of(MediaType.ALL));
    writer.write(body, MediaType.APPLICATION_JSON, request);
    return request.execute();
  }

  /**
   * The HTTP client of Java gives no text for the status 401, so the text may be empty.
   */
  private static Answer read(ClientHttpResponse response) throws IOException {
    ByteArrayOutputStream body = new ByteArrayOutputStream();
    IOException end = null;
    try {
      response.getBody().transferTo(body);
      if (body.size() < response.getHeaders().getContentLength()) {
        end = new EOFException();
      }
    } catch (IOException e) {
      end = e;
    }
    return new Answer(response.getStatusCode(), body.toString(findCharset(response)), Optional.ofNullable(end));
  }

  private static Charset findCharset(ClientHttpResponse response) {
    try {
      return Optional.ofNullable(response.getHeaders().getContentType()).map(MediaType::getCharset)
          .orElse(StandardCharsets.UTF_8);
    } catch (InvalidMediaTypeException e) {
      return StandardCharsets.UTF_8;
    }
  }

  private static JsonNode readJson(String text) {
    try {
      return JSON.readTree(text);
    } catch (JsonProcessingException e) {
      return MissingNode.getInstance();
    }
  }

  /**
   * A successful answer may break off before {@code "ok"} is read. Then the message may already be in the chat, so the
   * failure is about the connection.
   */
  private static Failure explain(Answer answer, String token) {
    HttpStatusCode status = answer.status();
    if (status.is2xxSuccessful() && answer.end().isPresent()) {
      return explain(answer.end().get());
    }
    String reason = StringUtils.abbreviate("Telegram answered " + status.value() + " " + hideToken(answer.text(), token),
        REASON_LENGTH);
    JsonNode parameters = readJson(answer.text()).path("parameters");
    long newChat = parameters.path("migrate_to_chat_id").asLong();
    if (newChat != 0) {
      return Failure.ofFinal(reason + ": the group has a new id, set " + newChat + " in the rule");
    }
    return switch (status.value()) {
      case UNAUTHORIZED -> Failure.ofFinal(reason.strip() + ": the bot token is wrong or revoked");
      /* A proxy returns 504 when Telegram did not answer in time. */
      case GATEWAY_TIMEOUT -> Failure.ofFinal(reason.strip() + ": the message may be in the chat");
      case TOO_MANY_REQUESTS -> explainPause(reason, Math.max(0, parameters.path("retry_after").asLong()));
      default -> status.is5xxServerError() ? new Failure(Kind.TEMPORARY, reason, Duration.ZERO) : Failure.ofFinal(reason);
    };
  }

  private static Failure explainPause(String reason, long seconds) {
    return new Failure(Kind.TEMPORARY, seconds == 0 ? reason : reason + ": try again in " + seconds + " seconds",
        Duration.ofSeconds(seconds));
  }

  /**
   * Hides the token in the text of an answer: a server other than Telegram may repeat the address of the request.
   */
  private static String hideToken(String answer, String token) {
    String secret = StringUtils.defaultIfEmpty(StringUtils.substringAfter(token, ":"), token);
    return StringUtils.replace(answer, secret, "***");
  }

  /**
   * Only an error before the request is sent allows a retry. After any other error the message may already be in the chat.
   * The text of the error is not used, because it may contain the address with the token.
   */
  private static Failure explain(IOException error) {
    String name = error.getClass().getSimpleName();
    return isBeforeRequest(error) ? new Failure(Kind.UNREACHABLE, "Telegram is not reached: " + name, Duration.ZERO)
        : Failure.ofFinal("Telegram has not answered, the message may be in the chat: " + name);
  }

  private static boolean isBeforeRequest(IOException error) {
    return error instanceof ConnectException || error instanceof NoRouteToHostException
        || error instanceof UnknownHostException || error instanceof SSLHandshakeException
        || error instanceof SocketTimeoutException && StringUtils.containsIgnoreCase(error.getMessage(), "connect")
        || error instanceof SocketException && StringUtils.containsIgnoreCase(error.getMessage(), "unreachable");
  }
}
