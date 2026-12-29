package com.epam.reportportal.extension.telegram.sender;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ch.qos.logback.classic.Level;
import com.epam.reportportal.extension.telegram.TelegramServer;
import com.epam.reportportal.extension.telegram.TelegramServer.Answer;
import com.epam.reportportal.extension.telegram.TestLog;
import com.epam.reportportal.extension.telegram.TestMessages;
import com.epam.reportportal.extension.telegram.sender.Failure.Kind;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

/**
 * Checks the sender with a local server that stands for Telegram.
 */
class TelegramSenderTest {

  private static final String KEY = "123456:secret";
  private static final Map<String, Object> WITH_TRIAGE = Map.of("chatId", "-1", "apiKey", KEY, "triage", true,
      "telegramOptions", Map.of("message_thread_id", 12));

  private TelegramServer server;
  private final Map<String, Long> remembered = new HashMap<>();

  @BeforeEach
  void startServer() throws IOException {
    server = new TelegramServer();
  }

  @AfterEach
  void stopServer() throws IOException {
    server.close();
  }

  /**
   * ReportPortal creates such a rule on the Notifications page.
   */
  @Test
  void isNotSentWithoutKey() {
    Optional<String> reason = Optional.of("The rule has no bot token: set it in Project Settings - Telegram");
    assertEquals(reason, send(Map.of("chatId", "-1")));
    assertEquals(reason, send(Map.of("chatId", "-1", "apiKey", " ")));
    assertEquals(List.of(), server.getRequests());
  }

  @Test
  void namesInLogEveryMessageThatIsNotSent() {
    server.answer(Answer.of(400, "no such chat"));
    try (TestLog log = new TestLog(TelegramSender.class)) {
      create().sendAll(List.of(message(WITH_TRIAGE), message(Map.of("chatId", "-1"))));
      create().replyAll(List.of(message(WITH_TRIAGE)));
      String refused = "The message of rule 'nightly' for launch 5 is not sent: Telegram answered 400 no such chat";
      assertEquals(List.of(refused, "The message of rule 'nightly' for launch 5 is not sent: The rule has no bot token: "
          + "set it in Project Settings - Telegram", refused), log.getMessages(Level.ERROR));
    }
  }

  @Test
  void remembersMessageThatMayGetReply() {
    server.answer(Answer.of(200, "{\"ok\":true,\"result\":{\"message_id\":34,\"chat\":{\"id\":-1}}}"));
    assertEquals(Optional.empty(), send());
    assertEquals(Map.of(), remembered);

    assertEquals(Optional.empty(), send(WITH_TRIAGE));
    assertEquals(Map.of("rule 'nightly' for launch 5", 34L), remembered);

    server.answer(Answer.of(200, "{\"ok\":true}"));
    assertEquals(Optional.empty(), send(WITH_TRIAGE));
    server.answer(Answer.of(400, "{\"ok\":false,\"result\":{\"message_id\":35}}"));
    assertTrue(send(WITH_TRIAGE).isPresent());
    assertEquals(Map.of("rule 'nightly' for launch 5", 34L), remembered);
  }

  @Test
  void repliesToRememberedMessage() throws IOException {
    remembered.put("rule 'nightly' for launch 5", 34L);
    assertEquals(Optional.empty(), reply());
    remembered.clear();
    assertEquals(Optional.empty(), reply());

    JsonNode reply = server.getRequests().get(0).read();
    assertEquals("{\"allow_sending_without_reply\":true,\"message_id\":34}",
        new ObjectMapper().writeValueAsString(new TreeMap<>(Map.of("message_id", reply.at("/reply_parameters/message_id"),
            "allow_sending_without_reply", reply.at("/reply_parameters/allow_sending_without_reply")))));
    assertEquals(12, reply.path("message_thread_id").asInt());
    assertEquals("text", reply.path("text").asText());
    assertTrue(server.getRequests().get(1).read().path("reply_parameters").isMissingNode());
    assertEquals(Map.of(), remembered, "the next reply goes to the message, not to this one");
  }

  @Test
  void saysWhyReplyIsNotSent() {
    server.answer(Answer.of(400, "message thread not found"));
    assertEquals(Optional.of(new Failure(Kind.FINAL, "Telegram answered 400 message thread not found", Duration.ZERO)),
        reply());
  }

  private Optional<Failure> reply() {
    return create().replyAll(List.of(message(WITH_TRIAGE))).get(0).failure();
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
    return new TelegramSender(new TelegramApi(new SimpleClientHttpRequestFactory(), server.getUrl()),
        TestMessages.sentMessages(remembered));
  }

  private static TelegramMessage message(Map<String, Object> details) {
    return TestMessages.message("nightly", details, "text");
  }
}
