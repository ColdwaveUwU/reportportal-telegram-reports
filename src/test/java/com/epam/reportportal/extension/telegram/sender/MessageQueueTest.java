package com.epam.reportportal.extension.telegram.sender;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import ch.qos.logback.classic.Level;
import com.epam.reportportal.extension.telegram.ManualExecutor;
import com.epam.reportportal.extension.telegram.TestLog;
import com.epam.reportportal.extension.telegram.TestMessages;
import com.epam.reportportal.extension.telegram.launch.FinishedLaunch;
import com.epam.reportportal.extension.telegram.sender.Failure.Kind;
import com.epam.reportportal.extension.telegram.sender.MessageQueue.Report;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

class MessageQueueTest {

  private final ManualExecutor executor = new ManualExecutor();
  /** The texts of the messages with the time of every attempt in seconds. */
  private final List<String> tries = new ArrayList<>();
  /** The texts of the messages that need nothing more. */
  private final List<String> settled = new ArrayList<>();
  /** The texts of the messages that another server sends. */
  private final List<String> taken = new ArrayList<>();
  /** The failures by the texts of the messages. Other messages are accepted. */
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
    assertEquals(List.of("d"), settled, "a is to be tried again");

    failures.clear();
    executor.advance(Duration.ofSeconds(34));
    assertEquals(2, tries.size());
    executor.advance(Duration.ofSeconds(1));
    assertEquals(List.of("a 0", "d 0", "a 35", "b 35", "c 35"), tries);

    executor.advance(Duration.ofHours(1));
    assertEquals(5, tries.size());
    assertEquals(List.of("d", "a", "b", "c"), settled);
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
    assertEquals(List.of("a", "b", "c"), settled, "nothing more can be done about a and b");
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
    try (TestLog log = new TestLog(MessageQueue.class)) {
      add("chat", "a", "b");
      executor.run();
      assertEquals(List.of("The message of rule 'nightly' for launch 5 is not sent"), log.getMessages(Level.ERROR));
    }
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

  /**
   * The message on its way may still arrive, so the log names it only when it has failed.
   */
  @Test
  void namesEveryMessageThatIsNotSentWhenItIsClosed() {
    failures.put("a", new Failure(Kind.TEMPORARY, "502", Duration.ZERO));
    failures.put("d", new Failure(Kind.TEMPORARY, "503", Duration.ZERO));
    try (TestLog log = new TestLog(MessageQueue.class)) {
      add("busy", "d");
      executor.run();
      meanwhile = queue::close;
      for (String rule : List.of("a", "b", "c")) {
        queue.add(TestMessages.message(rule, Map.of("chatId", "chat"), rule), report(rule));
      }
      executor.run();
      queue.add(TestMessages.message("late", Map.of("chatId", "chat"), "late"), report("late"));
      executor.advance(Duration.ofHours(1));
      assertEquals(List.of("The message of rule 'a' for launch 5 is not sent: 502",
          "The message of rule 'b' for launch 5 is not sent yet: the plugin is stopped",
          "The message of rule 'c' for launch 5 is not sent yet: the plugin is stopped",
          "The message of rule 'late' for launch 5 is not sent yet: the plugin is stopped",
          "The message of rule 'nightly' for launch 5 is not sent yet: the plugin is stopped"),
          log.getMessages(Level.ERROR).stream().sorted().toList());
      assertEquals(List.of(), settled, "the next start sends them");
    }
  }

  /**
   * ReportPortal closes the plugin file when it stops the plugin. The classes that read the answer may be missing then.
   */
  @Test
  void saysThatMessageMayBeInChatWhenItIsClosedMeanwhile() {
    meanwhile = () -> {
      queue.close();
      throw new NoClassDefFoundError("a class of the closed file");
    };
    try (TestLog log = new TestLog(MessageQueue.class)) {
      add("chat", "a");
      executor.advance(Duration.ofHours(1));
      assertEquals(List.of("a 0"), tries);
      assertEquals(List.of("The plugin is stopped before the answer about the message of rule 'nightly' for launch 5: "
          + "the message may be in the chat"), log.getMessages());
      assertEquals(List.of(), settled);
    }
  }

  @Test
  void isNamedWithoutToken() {
    assertEquals("rule 'nightly' for launch 5", message("chat", "a").toString());
    assertFalse(message("chat", "a").settings().toString().contains("secret"));
  }

  @Test
  void leavesOutWhatAnotherServerSends() {
    taken.add("a");
    try (TestLog log = new TestLog(MessageQueue.class)) {
      add("chat", "a", "b");
      executor.run();
      assertEquals(List.of("b 0"), tries);
      assertEquals(List.of("The message of rule 'nightly' for launch 5 is not sent: another server sends it"),
          log.getMessages());
      assertEquals(List.of("b"), settled);
    }
  }

  /**
   * The database is down, and then no other server can take the message.
   */
  @Test
  void sendsWhenItCannotAsk() {
    queue.add(message("chat", "a"), new Report() {
      @Override
      public boolean isWanted() {
        throw new IllegalStateException("the database is down");
      }

      @Override
      public void settle() {
        settled.add("a");
      }
    });
    executor.run();
    assertEquals(List.of("a 0"), tries);
    assertEquals(List.of("a"), settled);
  }

  private Report report(String text) {
    return new Report() {
      @Override
      public boolean isWanted() {
        return !taken.contains(text);
      }

      @Override
      public void settle() {
        settled.add(text);
      }
    };
  }

  private void add(String chat, String... texts) {
    for (String text : texts) {
      queue.add(message(chat, text), report(text));
    }
  }

  private static TelegramMessage message(String chat, String text) {
    return TestMessages.message("nightly", Map.of("chatId", chat, "apiKey", "1:secret"), text);
  }

  /**
   * The id of a bot does not tell the projects apart: it is not a secret, and a rule may have it with a wrong key.
   */
  @Test
  void projectsDoNotWaitForEachOtherInOneChat() {
    failures.put("foreign", new Failure(Kind.TEMPORARY, "429", Duration.ofMinutes(25)));
    add("chat", "foreign", "next");
    queue.add(new TelegramMessage(new FinishedLaunch(2L, 6L, Instant.EPOCH), 8L, "own", message("chat", "own").settings(),
        "own"), report("own"));
    executor.run();
    assertEquals(List.of("foreign 0", "own 0"), tries);
    failures.clear();
    executor.advance(Duration.ofHours(1));
    assertEquals(List.of("foreign 0", "own 0", "foreign 1500", "next 1500"), tries);
  }

  @Test
  void botsOfOneProjectKeepOrderInOneChat() {
    failures.put("a", new Failure(Kind.TEMPORARY, "429", Duration.ofSeconds(35)));
    add("chat", "a");
    queue.add(TestMessages.message("nightly", Map.of("chatId", "chat", "apiKey", "2:other"), "b"), report("b"));
    executor.run();
    assertEquals(List.of("a 0"), tries);
  }
}
