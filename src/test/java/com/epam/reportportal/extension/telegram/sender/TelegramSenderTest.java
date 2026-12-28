package com.epam.reportportal.extension.telegram.sender;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.rule.RuleSettings;
import com.epam.reportportal.extension.telegram.sender.Failure.Kind;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.SSLHandshakeException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

/**
 * Sends to a server on this machine in place of Telegram.
 */
class TelegramSenderTest {

  private static final String KEY = "123456:secret";
  private static final Map<String, Object> WITH_TRIAGE = Map.of("chatId", "-1", "apiKey", KEY, "triage", true,
      "telegramOptions", Map.of("message_thread_id", 12));

  private final List<String> requests = new CopyOnWriteArrayList<>();
  private HttpServer server;
  private int status = 200;
  private RestTemplate client = new RestTemplate();
  private Runnable beforeAnswer = () -> { };
  private String answer = "{\"ok\":true,\"result\":{\"message_id\":1}}";
  private final List<String> remembered = new ArrayList<>();
  private Optional<Long> found = Optional.empty();
  private final SentMessages sentMessages = new SentMessages(null, null) {
    @Override
    public void remember(TelegramMessage message, long id) {
      remembered.add(message + ": " + id);
    }

    @Override
    public Optional<Long> find(TelegramMessage message) {
      return found;
    }
  };

  @BeforeEach
  void startServer() throws IOException {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext("/", exchange -> {
      requests.add(exchange.getRequestURI() + " "
          + new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
      beforeAnswer.run();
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
    answer = "{\"ok\":false,\"description\":\"Bad Request: chat not found\"}";
    for (int refusal : new int[]{400, 401, 403, 404}) {
      status = refusal;
      Failure failure = trySend().orElseThrow();
      assertEquals(Kind.FINAL, failure.kind());
      assertTrue(failure.reason().startsWith("Telegram answered " + refusal), failure.reason());
    }
    status = 400;
    assertEquals(Optional.of("Telegram answered 400 " + answer), send());
  }

  @Test
  void saysHowLongTelegramAsksToWait() {
    status = 429;
    answer = "{\"ok\":false,\"error_code\":429,\"parameters\":{\"retry_after\":35}}";
    assertEquals(Optional.of(new Failure(Kind.TEMPORARY,
        "Telegram answered 429 " + answer + ": try again in 35 seconds", Duration.ofSeconds(35))), trySend());
    answer = "Too many";
    assertEquals(Optional.of(new Failure(Kind.TEMPORARY, "Telegram answered 429 Too many", Duration.ZERO)), trySend());
  }

  @Test
  void isWorthRepeatingWhenServerIsBroken() {
    answer = "<html>Bad Gateway</html>";
    for (int error : new int[]{500, 502, 503}) {
      status = error;
      assertEquals(Optional.of(new Failure(Kind.TEMPORARY, "Telegram answered " + error + " " + answer, Duration.ZERO)),
          trySend());
    }
  }

  @Test
  void namesNewIdOfGroup() {
    status = 400;
    answer = "{\"ok\":false,\"parameters\":{\"migrate_to_chat_id\":-1001234567890}}";
    assertEquals(Optional.of(new Failure(Kind.FINAL, "Telegram answered 400 " + answer
        + ": the group has a new id, set -1001234567890 in the rule", Duration.ZERO)), trySend());
  }

  @Test
  void isNotRepeatedWhenMessageMayBeInChat() {
    CountDownLatch checked = new CountDownLatch(1);
    beforeAnswer = () -> {
      try {
        checked.await(5, TimeUnit.SECONDS);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
    };
    SimpleClientHttpRequestFactory impatient = new SimpleClientHttpRequestFactory();
    impatient.setReadTimeout(Duration.ofMillis(200));
    client = new RestTemplate(impatient);
    assertEquals(Optional.of(new Failure(Kind.FINAL,
        "Telegram has not answered, the message may be in the chat: SocketTimeoutException", Duration.ZERO)), trySend());
    checked.countDown();
    assertEquals(1, requests.size());
  }

  /**
   * Java itself sends a request again when the connection is closed without an answer.
   */
  @Test
  void isSentOnceWhenConnectionIsClosed() {
    beforeAnswer = () -> {
      throw new IllegalStateException("closes the connection");
    };
    assertEquals(Kind.FINAL, trySend().orElseThrow().kind());
    assertEquals(1, requests.size());
  }

  @Test
  void isWorthRepeatingWhenTelegramIsNotReached() {
    server.stop(0);
    assertEquals(Optional.of(new Failure(Kind.UNREACHABLE, "Telegram is not reached: ConnectException", Duration.ZERO)),
        trySend());
    for (IOException error : new IOException[]{new SocketTimeoutException("Connect timed out"),
        new UnknownHostException("api.telegram.org"), new SSLHandshakeException("terminated"),
        new SocketException("Network is unreachable")}) {
      client = new RestTemplate((uri, method) -> {
        throw error;
      });
      assertEquals(Kind.UNREACHABLE, trySend().orElseThrow().kind(), error.toString());
    }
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
    assertEquals(Optional.of("Telegram is not reached: ConnectException"), send());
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

  @Test
  void remembersMessageThatMayGetReply() {
    answer = "{\"ok\":true,\"result\":{\"message_id\":34,\"chat\":{\"id\":-1}}}";
    assertEquals(Optional.empty(), send());
    assertEquals(List.of(), remembered);

    assertEquals(Optional.empty(), send(WITH_TRIAGE));
    assertEquals(List.of("rule 'nightly' for launch 5: 34"), remembered);

    answer = "{\"ok\":true}";
    assertEquals(Optional.empty(), send(WITH_TRIAGE));
    status = 400;
    answer = "{\"ok\":false,\"result\":{\"message_id\":35}}";
    assertTrue(send(WITH_TRIAGE).isPresent());
    assertEquals(1, remembered.size());
  }

  @Test
  void repliesToRememberedMessage() throws IOException {
    found = Optional.of(34L);
    assertEquals(Optional.empty(), create().reply(message(WITH_TRIAGE)));
    found = Optional.empty();
    assertEquals(Optional.empty(), create().reply(message(WITH_TRIAGE)));

    JsonNode reply = readBody(0);
    assertEquals("{\"allow_sending_without_reply\":true,\"message_id\":34}",
        new ObjectMapper().writeValueAsString(new TreeMap<>(Map.of("message_id", reply.at("/reply_parameters/message_id"),
            "allow_sending_without_reply", reply.at("/reply_parameters/allow_sending_without_reply")))));
    assertEquals(12, reply.path("message_thread_id").asInt());
    assertEquals("text", reply.path("text").asText());
    assertTrue(readBody(1).path("reply_parameters").isMissingNode(), requests.get(1));
    assertEquals(List.of(), remembered, "the next reply goes to the message, not to this one");
  }

  private JsonNode readBody(int request) throws IOException {
    return new ObjectMapper().readTree(requests.get(request).split(" ", 2)[1]);
  }

  private Optional<String> send() {
    return trySend().map(Failure::reason);
  }

  private Optional<Failure> trySend() {
    return trySend(Map.of("chatId", "-1", "apiKey", KEY));
  }

  private Optional<String> send(Map<String, Object> details) {
    return trySend(details).map(Failure::reason);
  }

  private Optional<Failure> trySend(Map<String, Object> details) {
    return create().send(message(details));
  }

  private TelegramSender create() {
    String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
    return new TelegramSender(null, null, sentMessages, client, url);
  }

  private static TelegramMessage message(Map<String, Object> details) {
    return new TelegramMessage(1L, 7L, "nightly", 5L, RuleSettings.of(details), "text");
  }
}
