package com.epam.reportportal.extension.telegram.sender;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.ManualExecutor;
import com.epam.reportportal.extension.telegram.rule.RuleSettings;
import com.epam.reportportal.extension.telegram.sender.Failure.Kind;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

class MessageQueueTest {

  private final ManualExecutor executor = new ManualExecutor();
  /** The texts with the seconds they were given to Telegram at. */
  private final List<String> tries = new ArrayList<>();
  /** By the texts; the others are sent. */
  private final Map<String, Failure> failures = new HashMap<>();
  private Runnable meanwhile = () -> { };
  private Function<TelegramMessage, Optional<TelegramMessage>> renewal = Optional::of;
  private final MessageQueue queue = new MessageQueue(message -> renewal.apply(message), message -> {
    tries.add(message.text() + " " + Duration.ofNanos(executor.getTime()).toSeconds());
    meanwhile.run();
    return Optional.ofNullable(failures.get(message.text()));
  }, executor, executor::getTime);

  @Test
  void waitsAsLongAsTelegramAsksAndKeepsOrderOfChat() {
    failures.put("a", new Failure(Kind.TEMPORARY, "429", Duration.ofSeconds(35)));
    add("chat", "a", "b", "c");
    add("other", "d");
    executor.run();
    assertEquals(List.of("a 0", "d 0"), tries);

    failures.clear();
    executor.advance(Duration.ofSeconds(34));
    assertEquals(2, tries.size());
    executor.advance(Duration.ofSeconds(1));
    assertEquals(List.of("a 0", "d 0", "a 35", "b 35", "c 35"), tries);

    executor.advance(Duration.ofHours(1));
    assertEquals(5, tries.size());
  }

  @Test
  void triesMoreAndMoreSeldomAndGivesUp() {
    failures.put("a", new Failure(Kind.UNREACHABLE, "ConnectException", Duration.ZERO));
    add("chat", "a", "b");
    executor.advance(Duration.ofHours(2));

    assertEquals(List.of("a 0", "a 5", "a 15", "a 35", "a 75", "a 155", "a 315", "a 615", "a 915", "a 1215", "a 1515",
        "b 1515"), tries);
  }

  @Test
  void givesUpWhatIsFinalOrIsAskedToWaitTooLong() {
    failures.put("a", new Failure(Kind.FINAL, "400", Duration.ZERO));
    failures.put("b", new Failure(Kind.TEMPORARY, "429", Duration.ofHours(1)));
    add("chat", "a", "b", "c");
    executor.advance(Duration.ofHours(2));
    assertEquals(List.of("a 0", "b 0", "c 0"), tries);
  }

  @Test
  void asksForMessageAgainWhenItsTurnComes() {
    failures.put("a", new Failure(Kind.TEMPORARY, "429", Duration.ofSeconds(35)));
    add("chat", "a", "b", "c");
    executor.run();
    renewal = message -> "c".equals(message.text()) ? Optional.of(message("chat", "changed")) : Optional.empty();
    executor.advance(Duration.ofHours(1));
    assertEquals(List.of("a 0", "changed 35"), tries);
  }

  @Test
  void sendsMessageAsItWasWhenItsRuleIsNotRead() {
    renewal = message -> {
      throw new IllegalStateException("no database");
    };
    add("chat", "a", "b");
    executor.run();
    assertEquals(List.of("a 0", "b 0"), tries);
  }

  @Test
  void goesOnAfterErrorOfOneMessage() {
    renewal = message -> {
      if ("a".equals(message.text())) {
        throw new NoClassDefFoundError("only this time");
      }
      return Optional.of(message);
    };
    add("chat", "a", "b");
    executor.run();
    add("chat", "c");
    executor.run();
    assertEquals(List.of("b 0", "c 0"), tries);
  }

  @Test
  void sendsNothingAfterItIsClosed() {
    failures.put("a", new Failure(Kind.TEMPORARY, "502", Duration.ZERO));
    add("chat", "a", "b");
    executor.run();
    queue.close();
    add("chat", "c");
    executor.advance(Duration.ofHours(1));
    assertEquals(List.of("a 0"), tries);
  }

  @Test
  void isClosedWhileTelegramIsAsked() {
    failures.put("a", new Failure(Kind.TEMPORARY, "502", Duration.ZERO));
    meanwhile = queue::close;
    add("chat", "a", "b");
    executor.advance(Duration.ofHours(1));
    assertEquals(List.of("a 0"), tries);
  }

  @Test
  void isNamedWithoutToken() {
    assertEquals("rule 'nightly' for launch 5", message("chat", "a").toString());
    assertTrue(message("chat", "a").settings().toString().contains("secret"));
  }

  private void add(String chat, String... texts) {
    for (String text : texts) {
      queue.add(message(chat, text));
    }
  }

  private static TelegramMessage message(String chat, String text) {
    return new TelegramMessage(1L, 7L, "nightly", 5L, RuleSettings.of(Map.of("chatId", chat, "apiKey", "1:secret")),
        text);
  }
}
