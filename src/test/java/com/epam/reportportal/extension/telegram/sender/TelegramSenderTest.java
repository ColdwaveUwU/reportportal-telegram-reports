package com.epam.reportportal.extension.telegram.sender;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.epam.reportportal.extension.telegram.binary.MessageTemplateStore;
import com.epam.reportportal.extension.telegram.event.launch.resolver.AttachmentResolver;
import com.epam.ta.reportportal.entity.launch.Launch;
import com.epam.ta.reportportal.entity.project.Project;
import com.epam.ta.reportportal.entity.project.email.SenderCase;
import com.epam.ta.reportportal.entity.project.email.SenderCaseOptions;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestTemplate;

/**
 * Sends to a server on this machine in place of Telegram.
 */
class TelegramSenderTest {

  private static final String KEY = "123456:secret";

  private final List<String> requests = new ArrayList<>();
  private HttpServer server;
  private int status = 200;
  private String answer = "{\"ok\":true,\"result\":{\"message_id\":1}}";

  @BeforeEach
  void startServer() throws IOException {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext("/", exchange -> {
      requests.add(exchange.getRequestURI() + " "
          + new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
      byte[] body = answer.getBytes(StandardCharsets.UTF_8);
      exchange.getResponseHeaders().add("Location", "/elsewhere");
      exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
      exchange.getResponseBody().write(body);
      exchange.close();
    });
    server.start();
  }

  @AfterEach
  void stopServer() {
    server.stop(0);
  }

  @Test
  void isSentWhenTelegramAccepts() {
    assertEquals(Optional.empty(), send());
    assertEquals(1, requests.size());
    assertEquals("/bot" + KEY + "/sendMessage", requests.get(0).split(" ")[0]);
  }

  @Test
  void namesWhatTelegramRefuses() {
    status = 400;
    answer = "{\"ok\":false,\"description\":\"Bad Request: chat not found\"}";
    assertEquals(Optional.of("Telegram answered 400 " + answer), send());
  }

  @Test
  void isNotSentWhenAnotherServerAnswers() {
    answer = "<html>Sign in</html>";
    assertEquals(Optional.of("Telegram answered 200 <html>Sign in</html>"), send());
    status = 301;
    answer = "";
    assertEquals(Optional.of("Telegram answered 301 "), send());
  }

  @Test
  void hidesKeyOfBot() {
    status = 404;
    answer = "{\"path\":\"/bot" + KEY + "/sendMessage\"}";
    assertEquals(Optional.of("Telegram answered 404 {\"path\":\"/bot123456:***/sendMessage\"}"), send());
    server.stop(0);
    assertEquals(Optional.of("ResourceAccessException"), send());
  }

  /**
   * Such is a rule added on the Notifications page of ReportPortal.
   */
  @Test
  void isNotSentWithoutKey() {
    Optional<String> reason = Optional.of("The rule has no bot token: set it in Project Settings - Telegram");
    assertEquals(reason, send(Map.of("chatId", "-1")));
    assertEquals(reason, send(Map.of("chatId", "-1", "apiKey", " ")));
    assertEquals(List.of(), requests);
  }

  private Optional<String> send() {
    return send(Map.of("chatId", "-1", "apiKey", KEY, "messageTemplate", "text"));
  }

  private Optional<String> send(Map<String, Object> details) {
    SenderCase rule = new SenderCase();
    rule.setRuleDetails(new SenderCaseOptions(details));
    AttachmentResolver resolver = new AttachmentResolver(new MessageTemplateStore("src/main/resources"),
        (id, attributes) -> Optional.empty());
    String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
    return new TelegramSender(resolver, new RestTemplate(), url).send(new Project(1L, "demo"), rule, new Launch(5L), "", "");
  }
}
