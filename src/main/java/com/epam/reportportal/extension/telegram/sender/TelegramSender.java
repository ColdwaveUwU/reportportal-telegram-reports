package com.epam.reportportal.extension.telegram.sender;

import com.epam.reportportal.extension.telegram.event.launch.resolver.AttachmentResolver;
import com.epam.ta.reportportal.entity.launch.Launch;
import com.epam.ta.reportportal.entity.project.Project;
import com.epam.ta.reportportal.entity.project.email.SenderCase;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestTemplate;

/**
 * Sends the message of a launch to the chat of a rule.
 */
public class TelegramSender {

  public static final String RULE_TYPE = "telegram";

  private static final Logger LOGGER = LoggerFactory.getLogger(TelegramSender.class);

  private static final String CHAT_ID = "chatId";
  private static final String API_KEY = "apiKey";
  private static final String MESSAGE_TEMPLATE = "messageTemplate";

  private final AttachmentResolver attachmentResolver;
  private final RestTemplate restTemplate;

  public TelegramSender(AttachmentResolver attachmentResolver, RestTemplate restTemplate) {
    this.attachmentResolver = attachmentResolver;
    this.restTemplate = restTemplate;
  }

  /**
   * Sends the message by the template of the rule.
   */
  public Optional<String> send(Project project, SenderCase rule, Launch launch, String launchLink) {
    return send(project, rule, launch, launchLink, getTemplate(rule));
  }

  /**
   * Sends the message by the given template. The text of a connection error is neither returned nor logged, since it holds
   * the address with the bot key.
   *
   * @return why the message is not sent, empty when it is
   */
  public Optional<String> send(Project project, SenderCase rule, Launch launch, String launchLink, String template) {
    String reason;
    try {
      String message = attachmentResolver.resolve(project.getName(), launch, launchLink, template);
      sendMessage(getOption(rule, API_KEY), Long.valueOf(getChat(rule)), message);
      return Optional.empty();
    } catch (NumberFormatException e) {
      reason = "the chat id is not a number";
    } catch (RestClientResponseException e) {
      reason = "Telegram answered " + e.getResponseBodyAsString();
    } catch (RuntimeException e) {
      reason = e.getClass().getSimpleName();
    }
    LOGGER.error("The message of rule '{}' for launch {} is not sent: {}", rule.getRuleName(), launch.getId(), reason);
    return Optional.of(reason);
  }

  public void sendMessage(String apiKey, Long chatId, String message) {
    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_JSON);
    Map<String, Object> body = Map.of("chat_id", chatId, "text", message, "parse_mode", "HTML");
    restTemplate.postForEntity("https://api.telegram.org/bot" + apiKey + "/sendMessage", new HttpEntity<>(body, headers),
        String.class);
  }

  public static String getTemplate(SenderCase rule) {
    return getOption(rule, MESSAGE_TEMPLATE);
  }

  public static String getChat(SenderCase rule) {
    return getOption(rule, CHAT_ID).strip();
  }

  private static String getOption(SenderCase rule, String name) {
    return Objects.toString(rule.getRuleDetails().getOptions().get(name), "");
  }
}
