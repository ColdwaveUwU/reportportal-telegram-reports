package com.epam.reportportal.extension.telegram.sender;

import com.epam.reportportal.extension.telegram.event.launch.resolver.AttachmentResolver;
import com.epam.reportportal.extension.telegram.rule.Condition;
import com.epam.reportportal.extension.telegram.rule.RuleSettings;
import com.epam.reportportal.extension.telegram.template.LaunchMessage;
import com.epam.ta.reportportal.entity.launch.Launch;
import com.epam.ta.reportportal.entity.project.Project;
import com.epam.ta.reportportal.entity.project.email.SenderCase;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestTemplate;

/**
 * Sends the message of a launch to the chat of a rule.
 */
public class TelegramSender {

  public static final String RULE_TYPE = "telegram";

  private static final Logger LOGGER = LoggerFactory.getLogger(TelegramSender.class);

  private static final Pattern ACCEPTED = Pattern.compile("\"ok\"\\s*:\\s*true");
  private static final int REASON_LENGTH = 500;
  private static final String NO_KEY = "The rule has no bot token: set it in Project Settings - Telegram";

  private final AttachmentResolver attachmentResolver;
  private final RestTemplate restTemplate;
  private final String apiUrl;

  /**
   * @param apiUrl the address of the Bot API: that of Telegram, or of a proxy or a server of your own
   */
  public TelegramSender(AttachmentResolver attachmentResolver, RestTemplate restTemplate, String apiUrl) {
    this.attachmentResolver = attachmentResolver;
    this.restTemplate = restTemplate;
    this.apiUrl = StringUtils.removeEnd(apiUrl, "/");
  }

  /**
   * Sends the message of a rule that nobody asked for: only when the launch meets the condition of the rule and the
   * template has something to say about it.
   */
  public void sendWhenDue(Project project, SenderCase rule, Launch launch, String launchLink) {
    try {
      RuleSettings settings = RuleSettings.of(rule);
      LaunchMessage message = attachmentResolver.resolve(project.getName(), launch, launchLink, settings);
      if (!message.text().isEmpty() && isDue(rule, launch, settings, message)) {
        send(rule, launch, settings, message.text());
      }
    } catch (RuntimeException e) {
      LOGGER.error("The message of rule '{}' for launch {} is not built", rule.getRuleName(), launch.getId(), e);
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
   * Sends the message of a rule whatever its condition is, unless something is wrong with the message.
   *
   * @param text a template in place of the one of the rule, which is used when the text is blank
   * @return why the message is not sent, empty when it is
   */
  public Optional<String> send(Project project, SenderCase rule, Launch launch, String launchLink, String text) {
    try {
      RuleSettings settings = RuleSettings.of(rule).withTemplate(text);
      LaunchMessage message = attachmentResolver.resolve(project.getName(), launch, launchLink, settings);
      return message.problems().isEmpty() ? send(rule, launch, settings, message.text())
          : Optional.of(String.join("; ", message.problems()));
    } catch (RuntimeException e) {
      LOGGER.error("The message of rule '{}' for launch {} is not built", rule.getRuleName(), launch.getId(), e);
      return Optional.of(e.getClass().getSimpleName());
    }
  }

  /**
   * The text of a connection error is neither returned nor logged, since it holds the address with the bot key. The key is
   * cut out of an answer too: a server that is not the Bot API may repeat the address in it. A rule added on the
   * Notifications page of ReportPortal has no key yet, unlike a duplicate made there.
   */
  private Optional<String> send(SenderCase rule, Launch launch, RuleSettings settings, String message) {
    String reason;
    try {
      if (settings.apiKey().isEmpty()) {
        reason = NO_KEY;
      } else {
        sendMessage(settings.apiKey(), settings.chatId(), message, settings.options());
        return Optional.empty();
      }
    } catch (RestClientResponseException e) {
      String secret = StringUtils.defaultIfEmpty(StringUtils.substringAfter(settings.apiKey(), ":"), settings.apiKey());
      reason = StringUtils.abbreviate("Telegram answered " + e.getStatusCode().value() + " "
          + StringUtils.replace(e.getResponseBodyAsString(), secret, "***"), REASON_LENGTH);
    } catch (RuntimeException e) {
      reason = e.getClass().getSimpleName();
    }
    LOGGER.error("The message of rule '{}' for launch {} is not sent: {}", rule.getRuleName(), launch.getId(), reason);
    return Optional.of(reason);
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
