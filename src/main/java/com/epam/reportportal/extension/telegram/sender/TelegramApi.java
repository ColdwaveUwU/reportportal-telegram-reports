package com.epam.reportportal.extension.telegram.sender;

import com.epam.reportportal.extension.telegram.rule.BotToken;
import com.epam.reportportal.extension.telegram.rule.RuleSettings.Address;
import com.epam.reportportal.extension.telegram.utils.Deadline;
import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequest;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Calls the {@code sendMessage} method of the Bot API.
 *
 * <p>The address of a request contains the bot token, so neither the plugin nor Spring may log it. That is why the class
 * does not use {@code RestTemplate}, which logs the address at DEBUG, or the address parser of Spring, which logs it at
 * TRACE. Java itself logs the address when the whole server logs at DEBUG. The plugin cannot prevent this.
 */
public class TelegramApi {

  private static final Pattern ENCODED_TWICE = Pattern.compile("%25(?=[0-9a-fA-F]{2})");

  /**
   * The time for a request together with its answer. A sending thread or a connection to the database is held no longer.
   */
  private static final Duration LIMIT = Duration.ofSeconds(40);

  private final MappingJackson2HttpMessageConverter writer = new MappingJackson2HttpMessageConverter();
  private final Supplier<BreakableClient> clients;
  private final String url;
  private final Duration limit;

  /**
   * @param url the address of the Bot API: Telegram, a proxy or your own server
   */
  public TelegramApi(String url) {
    this(JavaClient::new, url, LIMIT);
  }

  public TelegramApi(ClientHttpRequestFactory client, String url) {
    this(() -> client::createRequest, url, LIMIT);
  }

  TelegramApi(Supplier<BreakableClient> clients, String url, Duration limit) {
    this.clients = clients;
    this.url = encode(url);
    this.limit = limit;
  }

  /**
   * @param left the time that a command has left; a request never gets more than its own limit
   */
  TelegramApi within(Duration left) {
    return new TelegramApi(clients, url, left.compareTo(limit) < 0 ? left : limit);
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
   * @throws CancellationException when the plugin is stopped before the answer: the message may be in the chat
   */
  public long sendMessage(Address address, String message, Map<String, Object> options) throws NotSentException {
    if (!BotToken.isRight(address.token())) {
      throw new NotSentException(Failure.ofFinal(BotToken.MISTAKE));
    }
    Map<String, Object> body = new LinkedHashMap<>(options);
    body.putAll(Map.of("chat_id", address.chat(), "text", message, "parse_mode", "HTML"));
    ApiAnswer answer;
    try {
      answer = Deadline.keep(limit, () -> post(createUri(address.token()), body));
    } catch (IOException e) {
      throw new NotSentException(ApiFailures.explain(e));
    } catch (CancellationException e) {
      throw e;
    } catch (RuntimeException e) {
      throw new NotSentException(Failure.ofFinal(e.getClass().getSimpleName()));
    }
    if (!answer.isAccepted()) {
      throw new NotSentException(ApiFailures.explain(answer, address.token()));
    }
    return answer.readJson().path("result").path("message_id").asLong();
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

  private URI createUri(String token) {
    return URI.create(url + "/bot" + token + "/sendMessage");
  }

  private ApiAnswer post(URI address, Map<String, Object> body) throws IOException {
    BreakableClient client = clients.get();
    ClientHttpRequest request = client.createRequest(address, HttpMethod.POST);
    request.getHeaders().setAccept(List.of(MediaType.ALL));
    writer.write(body, MediaType.APPLICATION_JSON, request);
    try (ClientHttpResponse response = request.execute()) {
      return ApiAnswer.read(response, client::breakOff);
    }
  }
}
