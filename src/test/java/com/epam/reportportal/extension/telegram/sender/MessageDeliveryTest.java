package com.epam.reportportal.extension.telegram.sender;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ch.qos.logback.classic.Level;
import com.epam.reportportal.extension.telegram.ManualExecutor;
import com.epam.reportportal.extension.telegram.TelegramServer;
import com.epam.reportportal.extension.telegram.TelegramServer.Answer;
import com.epam.reportportal.extension.telegram.TelegramServer.Request;
import com.epam.reportportal.extension.telegram.TestLog;
import com.epam.reportportal.extension.telegram.TestMessages;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

/**
 * Checks the queue together with the sender and a local server that stands for Telegram.
 */
class MessageDeliveryTest {

  private static final String KEY = "123456:secret";

  private final ManualExecutor executor = new ManualExecutor();
  private TelegramServer server;

  @BeforeEach
  void startServer() throws IOException {
    server = new TelegramServer();
  }

  @AfterEach
  void stopServer() throws IOException {
    server.close();
  }

  @Test
  void doesNotRepeatMessageThatProxyHasNotWaitedFor() {
    server.answer(Answer.of(504, "Gateway Timeout"));
    queue(executor).add(message("-1", "a"), TestMessages.ALWAYS);
    executor.advance(Duration.ofHours(1));
    assertEquals(List.of("a"), getTexts("-1"));
  }

  @Test
  void keepsOrderAndSendsEveryMessageOnceThroughFailures() {
    server.answer(request -> request.body().contains("3") && countSame(request) == 1
        ? Answer.of(429, "{\"parameters\":{\"retry_after\":35}}") : TelegramServer.ACCEPTED);
    MessageQueue queue = queue(executor);
    for (int number = 1; number <= 5; number++) {
      queue.add(message("@one", "a" + number), TestMessages.ALWAYS);
      queue.add(message("@two", "b" + number), TestMessages.ALWAYS);
    }
    executor.advance(Duration.ofHours(1));
    assertEquals(List.of("a1", "a2", "a3", "a3", "a4", "a5"), getTexts("@one"));
    assertEquals(List.of("b1", "b2", "b3", "b3", "b4", "b5"), getTexts("@two"));
  }

  @Test
  void slowChatsDoNotHoldUpOthers() throws InterruptedException {
    BlockingQueue<String> quick = new LinkedBlockingQueue<>();
    server.answer(request -> {
      if (request.body().contains("slow")) {
        return TelegramServer.NONE;
      }
      quick.add(request.body());
      return TelegramServer.ACCEPTED;
    });
    ScheduledExecutorService threads = Executors.newScheduledThreadPool(4);
    try {
      MessageQueue queue = queue(threads);
      IntStream.rangeClosed(1, 3).forEach(chat -> queue.add(message("-" + chat, "slow"), TestMessages.ALWAYS));
      queue.add(message("-4", "quick"), TestMessages.ALWAYS);
      assertTrue(quick.poll(10, TimeUnit.SECONDS).contains("quick"));
    } finally {
      threads.shutdownNow();
    }
  }

  @Test
  void hasNoTokenInLog() {
    List<Answer> answers = List.of(Answer.of(400, "/bot" + KEY + "/"), Answer.of(200, KEY), Answer.of(500, KEY),
        Answer.of(504, KEY), TelegramServer.CLOSED);
    try (TestLog log = new TestLog(MessageQueue.class)) {
      for (Answer answer : answers) {
        server.answer(answer);
        queue(executor).add(message("-1", "a"), TestMessages.ALWAYS);
        executor.run();
      }
      assertEquals(4, log.getMessages(Level.ERROR).size());
      assertEquals(1, log.getMessages(Level.WARN).size());
      assertTrue(log.getMessages().stream().noneMatch(line -> line.contains("secret")), log.getMessages().toString());
    }
  }

  private MessageQueue queue(ScheduledExecutorService threads) {
    TelegramSender sender = new TelegramSender(new TelegramApi(new SimpleClientHttpRequestFactory(), server.getUrl()),
        TestMessages.nothingToRemember());
    return new MessageQueue(Optional::of, sender::send, threads, executor::getTime);
  }

  private long countSame(Request request) {
    return server.getRequests().stream().filter(request::equals).count();
  }

  private List<String> getTexts(String chat) {
    return server.getRequests().stream().filter(request -> read(request, "chat_id").equals(chat))
        .map(request -> read(request, "text")).toList();
  }

  private static String read(Request request, String field) {
    try {
      return request.read().path(field).asText();
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }

  private static TelegramMessage message(String chat, String text) {
    return TestMessages.message("nightly", Map.of("chatId", chat, "apiKey", KEY), text);
  }
}
