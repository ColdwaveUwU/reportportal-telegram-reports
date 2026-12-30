package com.epam.reportportal.extension.telegram.sender;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.TelegramServer;
import com.epam.reportportal.extension.telegram.TelegramServer.Answer;
import com.epam.reportportal.extension.telegram.TelegramServer.Request;
import com.epam.reportportal.extension.telegram.TestLog;
import com.epam.reportportal.extension.telegram.TestTelegram;
import com.epam.reportportal.extension.telegram.rule.RuleSettings.Address;
import com.epam.reportportal.extension.telegram.sender.Failure.Kind;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.stream.Stream;
import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.ClientHttpRequest;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.ClientHttpResponse;

/**
 * Checks the requests to the Bot API and the successful answers.
 */
class TelegramApiTest extends TelegramApiFixture {

  /**
   * Spring writes some lines to a logger with a prefix of its own.
   */
  private static final String[] SPRING = {"org.springframework", "_org.springframework"};

  @Test
  void makesRequestOfBotApi() throws Exception {
    Map<String, Object> options = new HashMap<>(Map.of("message_thread_id", 12, "chat_id", "is not replaced", "reply_markup",
        Map.of("rows", List.of(1, true))));
    options.put("empty", null);
    server.answer(Answer.of(200, "{\"ok\":true,\"result\":{\"message_id\":34}}"));
    assertEquals(34, new TelegramApi(client, server.getUrl())
        .sendMessage(new Address("@chat", KEY), "<b>Я\n🔥</b>", options));

    Request request = server.getRequests().get(0);
    assertEquals("POST /bot" + KEY + "/sendMessage", request.method() + " " + request.path());
    assertEquals(new ObjectMapper().readTree("{\"chat_id\":\"@chat\",\"text\":\"<b>Я\\n🔥</b>\",\"parse_mode\":\"HTML\","
        + "\"message_thread_id\":12,\"reply_markup\":{\"rows\":[1,true]},\"empty\":null}"), request.read());
    assertEquals("application/json", request.headers().get("content-type"));
    assertEquals("*/*", request.headers().get("accept"));
    assertEquals(Set.of("accept", "content-type", "user-agent", "host", "connection", "transfer-encoding"),
        request.headers().keySet());
  }

  /**
   * A token is a part of the address, so another character could lead to another place of the server.
   */
  @Test
  void sendsNothingWithTokenOfAnotherForm() {
    for (String token : List.of("token", "1:", ":a", "a:b", "x/../../internal/admin", "1:a/../b", "1:a\\b", "1:a%2fb",
        "1:a b", "1:a\n", "1:a?b", "1:a#b", "1:a:b", "1:\u044F", "\u0661:a", "enc:abc")) {
      assertEquals(Optional.of(Failure.ofFinal("The bot token is wrong: it has to be a number, a colon and a key of "
          + "letters, digits, _ and -. Copy it again from BotFather")), trySend(token), token);
    }
    assertEquals(List.of(), server.getRequests());
    assertEquals(Optional.empty(), send("1234567890:AAE-x_1"));
  }

  /**
   * The administrator of the server writes this setting, so every address that works in a browser must work here.
   */
  @Test
  void takesAddressOfServerAsItIsWritten() {
    Map<String, String> paths = new LinkedHashMap<>();
    paths.put("", "");
    paths.put("/", "");
    paths.put("//", "");
    paths.put("/a//b/", "/a/b");
    paths.put("/a b", "/a%20b");
    paths.put("/a%20b%25", "/a%20b%25");
    paths.put("/100%", "/100%25");
    paths.put("/{a}|b", "/%7Ba%7D%7Cb");
    paths.put("/путь", "/%D0%BF%D1%83%D1%82%D1%8C");
    String server = StringUtils.removeEnd(this.server.getUrl(), "/");
    paths.forEach((written, path) -> {
      this.server.getRequests().clear();
      assertEquals(Optional.empty(), trySend(new TelegramApi(client, server + written), KEY), written);
      assertEquals(path + "/bot" + KEY + "/sendMessage", this.server.getRequests().get(0).path(), written);
    });
    assertEquals(Optional.of("IllegalArgumentException"),
        trySend(new TelegramApi(client, "http://a server:port"), KEY).map(Failure::reason));
  }

  /**
   * The message is in the chat, although the answer has a wrong length or a wrong end.
   */
  @Test
  void takesWhatSaysItIsAcceptedBeforeItsLength() {
    for (String head : List.of("Content-Length: 500\r\n\r\n", "Transfer-Encoding: chunked\r\n\r\n2b\r\n")) {
      server.answer(new Answer("HTTP/1.1 200 x\r\n" + head + "{\"ok\":true,\"result\":{\"message_id\":1234567}}", true));
      assertEquals(Optional.empty(), trySend(), head);
    }
  }

  @Test
  void readsAnswerInItsCharset() {
    String form = "HTTP/1.1 502 x\r\nContent-Length: 2\r\nContent-Type: %s\r\n\r\nЯ";
    Map.of("text/html", "Я", "application/json", "Я", "text/html; charset=ISO-8859-1", "\u00D0\u00AF", "of no kind", "Я",
        "text/html; charset=unknown", "Я").forEach((type, text) -> {
          server.answer(new Answer(form.formatted(type), false));
          assertEquals(new Failure(Kind.TEMPORARY, "Telegram answered 502 " + text, Duration.ZERO), trySend().orElseThrow());
        });
    server.answer(new Answer("HTTP/1.1 200 x\r\nContent-Length: 11\r\nContent-Type: of no kind\r\n\r\n"
        + "{\"ok\":true}", false));
    assertEquals(Optional.empty(), send());
  }

  @Test
  void closesAnswer() {
    AtomicInteger closed = new AtomicInteger();
    for (int status : new int[]{200, 500}) {
      ClientHttpRequestFactory answering = new TestTelegram((address, message) -> new TestTelegram.Answer(status, "x"));
      client = (address, method) -> {
        ClientHttpRequest request = answering.createRequest(address, method);
        return (ClientHttpRequest) Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[]{ClientHttpRequest.class},
            (proxy, called, arguments) -> "execute".equals(called.getName())
                ? countClosing(request.execute(), closed) : called.invoke(request, arguments));
      };
      send();
    }
    assertEquals(2, closed.get());
  }

  private ClientHttpResponse countClosing(ClientHttpResponse response, AtomicInteger closed) {
    return (ClientHttpResponse) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{ClientHttpResponse.class},
        (proxy, called, arguments) -> {
          if ("close".equals(called.getName())) {
            closed.incrementAndGet();
          }
          return called.invoke(response, arguments);
        });
  }

  /**
   * Java is not checked: it logs the address when the whole server logs at DEBUG.
   */
  @Test
  void keepsTokenOutOfLogsOfSpring() {
    List<String> lines = new CopyOnWriteArrayList<>();
    try (TestLog usual = new TestLog(SPRING); JavaLog java = new JavaLog(SPRING, lines)) {
      send();
      server.answer(Answer.of(400, "chat not found"));
      send();
      server.answer(TelegramServer.CLOSED);
      send();
      lines.addAll(usual.getMessages());
    }
    assertEquals(3, server.getRequests().size());
    assertTrue(lines.stream().noneMatch(line -> line.contains("secret")), lines.toString());
  }

  /**
   * In this test Spring writes to the log of Java. In ReportPortal it writes to the usual log.
   */
  private static class JavaLog extends Handler implements AutoCloseable {

    private final List<Logger> loggers;
    private final List<String> lines;

    private JavaLog(String[] names, List<String> lines) {
      this.lines = lines;
      loggers = Stream.of(names).map(Logger::getLogger).toList();
      loggers.forEach(logger -> {
        logger.setLevel(Level.ALL);
        logger.addHandler(this);
      });
    }

    @Override
    public void publish(LogRecord line) {
      lines.add(line.getMessage());
    }

    @Override
    public void flush() {
    }

    @Override
    public void close() {
      loggers.forEach(logger -> {
        logger.setLevel(null);
        logger.removeHandler(this);
      });
    }
  }

  @Test
  void isSentWhenTelegramAccepts() {
    assertEquals(Optional.empty(), send());
    assertEquals(1, server.getRequests().size());
    assertEquals("/bot" + KEY + "/sendMessage", server.getRequests().get(0).path());
  }

  @Test
  void survivesAnswersThatAreNotOfTelegram() {
    for (String body : List.of("", "null", "[]", "{", "{\"ok\":false}", "{\"ok\":\"true\"}")) {
      server.answer(Answer.of(200, body));
      assertEquals(new Failure(Kind.FINAL, "Telegram answered 200 " + body, Duration.ZERO), trySend().orElseThrow());
      server.answer(Answer.of(429, body));
      assertEquals(new Failure(Kind.TEMPORARY, "Telegram answered 429 " + body, Duration.ZERO), trySend().orElseThrow());
    }
    for (String wait : List.of("-5", "\"x\"", "null", "0")) {
      server.answer(Answer.of(429, "{\"parameters\":{\"retry_after\":" + wait + "}}"));
      assertEquals(Duration.ZERO, trySend().orElseThrow().pause(), wait);
    }
  }

  /**
   * Telegram may close an old connection, and the next message must not be lost because of this.
   */
  @Test
  void isSentAfterConnectionIsClosedByTelegram() {
    server.answer(TelegramServer.ACCEPTED.andClose());
    for (int number = 0; number < 10; number++) {
      assertEquals(Optional.empty(), send());
    }
    assertEquals(10, server.getRequests().size());
  }
}
