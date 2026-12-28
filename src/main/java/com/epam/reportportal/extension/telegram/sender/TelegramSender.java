package com.epam.reportportal.extension.telegram.sender;

import com.epam.reportportal.extension.telegram.rule.Condition;
import com.epam.reportportal.extension.telegram.rule.RuleSettings;
import com.epam.reportportal.extension.telegram.sender.Failure.Kind;
import com.epam.reportportal.extension.telegram.template.LaunchMessage;
import com.epam.ta.reportportal.entity.launch.Launch;
import com.epam.ta.reportportal.entity.project.Project;
import com.epam.ta.reportportal.entity.project.email.SenderCase;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.MissingNode;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import javax.net.ssl.SSLHandshakeException;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestTemplate;

/**
 * Builds the message of a launch by a rule and sends it to the chat of the rule.
 */
public class TelegramSender {

  public static final String RULE_TYPE = "telegram";

  private static final Logger LOGGER = LoggerFactory.getLogger(TelegramSender.class);

  private static final Pattern ACCEPTED = Pattern.compile("\"ok\"\\s*:\\s*true");
  private static final int REASON_LENGTH = 500;
  private static final int TOO_MANY_REQUESTS = 429;
  private static final ObjectMapper JSON = new ObjectMapper();
  private static final String NO_KEY = "The rule has no bot token: set it in Project Settings - Telegram";

  private final MessageBuilder messageBuilder;
  private final RestTemplate restTemplate;
  private final String apiUrl;

  /**
   * @param apiUrl the address of the Bot API: that of Telegram, or of a proxy or a server of your own
   */
  public TelegramSender(MessageBuilder messageBuilder, RestTemplate restTemplate, String apiUrl) {
    this.messageBuilder = messageBuilder;
    this.restTemplate = restTemplate;
    this.apiUrl = StringUtils.removeEnd(apiUrl, "/");
  }

  /**
   * Builds the message of a rule that nobody asked for.
   *
   * @return empty when the launch does not meet the condition of the rule or the template has nothing to say about it
   */
  public Optional<TelegramMessage> buildWhenDue(Project project, SenderCase rule, Launch launch, String launchLink) {
    try {
      RuleSettings settings = RuleSettings.of(rule);
      LaunchMessage message = messageBuilder.build(project.getName(), launch, launchLink, settings);
      return message.text().isEmpty() || !isDue(rule, launch, settings, message) ? Optional.empty()
          : Optional.of(new TelegramMessage(rule.getRuleName(), launch.getId(), settings, message.text()));
    } catch (RuntimeException e) {
      LOGGER.error("The message of rule '{}' for launch {} is not built", rule.getRuleName(), launch.getId(), e);
      return Optional.empty();
    }
  }

  /**
   * A condition that cannot be read holds nothing back: a needless message is seen, a missing one is not.
   */
  private static boolean isDue(SenderCase rule, Launch launch, RuleSettings settings, LaunchMessage message) {
    try {
      return Condition.isMet(settings.condition(), message.values());
    } catch (IllegalArgumentException e) {
      LOGGER.warn("The condition of rule '{}' is left out for launch {}: {}", rule.getRuleName(), launch.getId(),
          e.getMessage());
      return true;
    }
  }

  /**
   * Sends a message once. The text of a connection error is not given away, since it holds the address with the bot key.
   * A rule added on the Notifications page of ReportPortal has no key yet, unlike a duplicate made there.
   *
   * @return why the message is not sent, empty when it is
   */
  public Optional<Failure> send(TelegramMessage message) {
    RuleSettings settings = message.settings();
    if (settings.apiKey().isEmpty()) {
      return Optional.of(new Failure(Kind.FINAL, NO_KEY, Duration.ZERO));
    }
    try {
      sendMessage(settings.apiKey(), settings.chatId(), message.text(), settings.options());
      return Optional.empty();
    } catch (RestClientResponseException e) {
      return Optional.of(explain(e, settings.apiKey()));
    } catch (ResourceAccessException e) {
      return Optional.of(explain(e.getCause()));
    } catch (RuntimeException e) {
      return Optional.of(new Failure(Kind.FINAL, e.getClass().getSimpleName(), Duration.ZERO));
    }
  }

  /**
   * The key is cut out of the answer: a server that is not the Bot API may repeat the address in it.
   */
  private static Failure explain(RestClientResponseException refusal, String apiKey) {
    String body = refusal.getResponseBodyAsString();
    int status = refusal.getStatusCode().value();
    String secret = StringUtils.defaultIfEmpty(StringUtils.substringAfter(apiKey, ":"), apiKey);
    String reason = StringUtils.abbreviate("Telegram answered " + status + " " + StringUtils.replace(body, secret, "***"),
        REASON_LENGTH);
    JsonNode parameters = readParameters(body);
    long newChat = parameters.path("migrate_to_chat_id").asLong();
    if (newChat != 0) {
      return new Failure(Kind.FINAL, reason + ": the group has a new id, set " + newChat + " in the rule", Duration.ZERO);
    }
    long seconds = status == TOO_MANY_REQUESTS ? Math.max(0, parameters.path("retry_after").asLong()) : 0;
    return new Failure(status == TOO_MANY_REQUESTS || refusal.getStatusCode().is5xxServerError() ? Kind.TEMPORARY
        : Kind.FINAL, seconds == 0 ? reason : reason + ": try again in " + seconds + " seconds",
        Duration.ofSeconds(seconds));
  }

  private static JsonNode readParameters(String body) {
    try {
      return JSON.readTree(body).path("parameters");
    } catch (JsonProcessingException e) {
      return MissingNode.getInstance();
    }
  }

  /**
   * Only an error before the request is sent is safe to repeat: after any other the message may be in the chat.
   */
  private static Failure explain(Throwable error) {
    boolean isUnreachable = error instanceof ConnectException || error instanceof NoRouteToHostException
        || error instanceof UnknownHostException || error instanceof SSLHandshakeException
        || error instanceof SocketTimeoutException && StringUtils.containsIgnoreCase(error.getMessage(), "connect")
        || error instanceof SocketException && StringUtils.containsIgnoreCase(error.getMessage(), "unreachable");
    String name = error == null ? "" : error.getClass().getSimpleName();
    return isUnreachable ? new Failure(Kind.UNREACHABLE, "Telegram is not reached: " + name, Duration.ZERO)
        : new Failure(Kind.FINAL, "Telegram has not answered, the message may be in the chat: " + name, Duration.ZERO);
  }

  /**
   * @param options any other fields of the method sendMessage of the Bot API
   * @throws RestClientResponseException when the message is not accepted; a redirect and a page of a proxy are such an
   *                                     answer as well, though they are no errors of HTTP
   */
  public void sendMessage(String apiKey, String chatId, String message, Map<String, Object> options) {
    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_JSON);
    Map<String, Object> body = new LinkedHashMap<>(options);
    body.putAll(Map.of("chat_id", chatId, "text", message, "parse_mode", "HTML"));
    ResponseEntity<String> answer = restTemplate.postForEntity(apiUrl + "/bot" + apiKey + "/sendMessage",
        new HttpEntity<>(body, headers), String.class);
    String text = StringUtils.defaultString(answer.getBody());
    if (!ACCEPTED.matcher(text).find()) {
      throw new RestClientResponseException("The message is not accepted", answer.getStatusCode(), "", answer.getHeaders(),
          text.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);
    }
  }
}
