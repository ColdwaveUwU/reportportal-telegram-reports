package com.epam.reportportal.extension.telegram.sender;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.TestMessages;
import com.epam.reportportal.extension.telegram.TestTelegram;
import com.epam.reportportal.extension.telegram.TestTelegram.Answer;
import com.epam.reportportal.extension.telegram.sender.SendingTurns.Limit;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * Checks how many commands send at once and how long each one may take.
 */
class SendingTurnsTest {

  private static final Optional<String> BUSY = Optional.of(
      "Too many messages are being sent now, this one is not sent: try again in a minute");
  private static final Optional<String> LATE = Optional.of(
      "The time is over, because Telegram is slow. This message is not sent: try again in a minute");
  private static final Optional<String> SENT = Optional.empty();

  /** Runs while Telegram answers a message with this text. */
  private Consumer<String> meanwhile = text -> { };
  private long now;
  private final TelegramSender sender = new TelegramSender(new TelegramApi(new TestTelegram((address, message) -> {
    meanwhile.accept((String) message.get("text"));
    return new Answer(200, "{\"ok\":true}");
  }), "http://telegram.example"), TestMessages.nothingToRemember(),
      new SendingTurns(new Limit(4, 4), new Limit(4, 4), Duration.ZERO), () -> now);

  /**
   * The queue has threads of its own and holds no connection to the database, so it is not limited.
   */
  @Test
  void refusesCommandWhileFourAreSending() {
    List<Optional<String>> refused = new ArrayList<>();
    meanwhile = text -> {
      int number = Integer.parseInt(text);
      if (number < 4) {
        CompletableFuture.runAsync(() -> assertEquals(List.of(SENT), send(String.valueOf(number + 1)))).join();
      } else if (number == 4) {
        refused.addAll(send("5", "6"));
        refused.addAll(getReasons(sender.replyAll(List.of(message("7")))));
        refused.add(sender.send(message("8")).map(Failure::reason));
      }
    };
    for (int round = 0; round < 2; round++) {
      refused.clear();
      assertEquals(List.of(SENT), send("1"));
      assertEquals(List.of(BUSY, BUSY, BUSY, SENT), refused);
    }
  }

  /**
   * A script may send several reports at once, and Telegram is usually quick.
   */
  @Test
  void letsFewCommandsWait() throws Exception {
    SendingTurns turns = new SendingTurns(new Limit(1, 1), new Limit(2, 2), Duration.ofSeconds(20));
    CountDownLatch isSending = new CountDownLatch(1);
    CountDownLatch isAnswered = new CountDownLatch(1);
    CompletableFuture<String> first = CompletableFuture.supplyAsync(() -> turns.take(1L, () -> {
      isSending.countDown();
      return await(isAnswered) ? "first" : "late";
    }, () -> "refused"));
    assertTrue(await(isSending));
    CompletableFuture<String> second = CompletableFuture.supplyAsync(() -> turns.take(1L, () -> "second", () -> "refused"));
    /* Until the second one stands in the only waiting place, others may take it: then they wait too. */
    while (!turns.isFull()) {
      Thread.onSpinWait();
    }
    assertEquals("refused", turns.take(1L, () -> "third", () -> "refused"));
    isAnswered.countDown();
    assertEquals(List.of("first", "second"), List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS)));
    assertEquals("later", turns.take(1L, () -> "later", () -> "refused"));
  }

  /**
   * A waiting command holds a connection to the database, so it gives up soon and gives its place back.
   */
  @Test
  void doesNotLetCommandWaitLong() {
    SendingTurns turns = new SendingTurns(new Limit(1, 1), new Limit(2, 2), Duration.ofMillis(50));
    for (int round = 0; round < 3; round++) {
      assertEquals("refused", turns.take(1L, () -> CompletableFuture.supplyAsync(
          () -> turns.take(1L, () -> "sent", () -> "refused")).join(), () -> "busy"));
    }
  }

  /**
   * Otherwise one user could keep everybody else from sending by hand.
   */
  @Test
  void leavesPlacesToOtherProjects() {
    SendingTurns turns = new SendingTurns(new Limit(4, 2), new Limit(5, 4), Duration.ZERO);
    List<String> results = turns.take(1L, () -> turns.take(1L, () -> List.of(turns.take(1L, () -> "third", () -> "refused"),
        turns.take(2L, () -> "other", () -> "refused")), List::of), List::of);
    assertEquals(List.of("refused", "other"), results);
    assertEquals("again", turns.take(1L, () -> "again", () -> "refused"));
  }

  private static boolean await(CountDownLatch latch) {
    try {
      return latch.await(20, TimeUnit.SECONDS);
    } catch (InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }

  @Test
  void givesTurnBackAfterError() {
    meanwhile = text -> {
      throw new CancellationException();
    };
    IntStream.range(0, 5).forEach(number -> assertThrows(CancellationException.class, () -> send("a")));
    meanwhile = text -> { };
    assertEquals(List.of(SENT), send("a"));
  }

  @Test
  void leavesOutRulesForWhichCommandHasNoTime() {
    meanwhile = text -> now += Duration.ofSeconds(12).toNanos();
    assertEquals(List.of(SENT, SENT, SENT, LATE, LATE), send("a", "b", "c", "d", "e"));
    assertEquals(List.of(SENT), send("d"), "every command has its own time");
  }

  private List<Optional<String>> send(String... texts) {
    return getReasons(sender.sendAll(List.of(texts).stream().map(SendingTurnsTest::message).toList()));
  }

  private static List<Optional<String>> getReasons(List<Outcome> outcomes) {
    return outcomes.stream().map(outcome -> outcome.failure().map(Failure::reason)).toList();
  }

  private static TelegramMessage message(String text) {
    return TestMessages.message("nightly", Map.of("chatId", "-1", "apiKey", "1:key"), text);
  }
}
