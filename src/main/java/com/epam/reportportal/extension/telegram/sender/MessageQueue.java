package com.epam.reportportal.extension.telegram.sender;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.LongSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Sends the messages nobody waits for, and sends again those Telegram could not take. The messages of one chat go one
 * by one in the order they came in, so the later ones wait for a repeated one; the chats do not wait for each other.
 */
public class MessageQueue {

  private static final Logger LOGGER = LoggerFactory.getLogger(MessageQueue.class);

  private static final Duration FIRST_PAUSE = Duration.ofSeconds(5);
  private static final Duration LONGEST_PAUSE = Duration.ofMinutes(5);
  /**
   * How old a message may get: later on its launch is no news.
   */
  private static final Duration LIMIT = Duration.ofMinutes(30);

  private final Function<TelegramMessage, Optional<TelegramMessage>> renewal;
  private final Function<TelegramMessage, Optional<Failure>> sender;
  private final ScheduledExecutorService executor;
  private final LongSupplier time;
  /**
   * The first message of a chat is the one that is being sent or waits to be sent again.
   */
  private final Map<String, Queue<Entry>> chats = new HashMap<>();
  private boolean closed;

  /**
   * @param renewal what a message is when its turn comes, which may be long after it was built; empty when its rule does
   *                not send it any more
   * @param sender  sends a message once and tells why it is not sent
   * @param time    nanoseconds, as those of {@link System#nanoTime()}
   */
  public MessageQueue(Function<TelegramMessage, Optional<TelegramMessage>> renewal,
      Function<TelegramMessage, Optional<Failure>> sender, ScheduledExecutorService executor, LongSupplier time) {
    this.renewal = renewal;
    this.sender = sender;
    this.executor = executor;
    this.time = time;
  }

  public synchronized void add(TelegramMessage message) {
    if (closed) {
      logStopped(message);
      return;
    }
    String chat = message.settings().chatId();
    Queue<Entry> messages = chats.computeIfAbsent(chat, key -> new ArrayDeque<>());
    messages.add(new Entry(message, time.getAsLong()));
    if (messages.size() == 1) {
      sendFirst(chat, Duration.ZERO);
    }
  }

  /**
   * Gives up all that is not sent yet. A message on its way to Telegram may still get there.
   */
  public synchronized void close() {
    closed = true;
    chats.values().stream().flatMap(Queue::stream).filter(entry -> !entry.isOnItsWay)
        .forEach(entry -> logStopped(entry.message));
    chats.clear();
  }

  private void sendFirst(String chat, Duration pause) {
    Entry entry = chats.get(chat).element();
    executor.schedule(() -> send(chat, entry), pause.toMillis(), TimeUnit.MILLISECONDS);
  }

  private void send(String chat, Entry entry) {
    synchronized (this) {
      if (closed) {
        return;
      }
      entry.isOnItsWay = true;
    }
    Optional<Failure> failure = sendOnce(entry.message);
    synchronized (this) {
      entry.isOnItsWay = false;
      entry.attempts++;
      Optional<Duration> pause = closed ? Optional.empty() : failure.flatMap(reason -> getPause(entry, reason));
      if (pause.isPresent()) {
        LOGGER.warn("The message of {} is not sent yet, the next try is in {} s: {}", entry.message,
            pause.get().toSeconds(), failure.get().reason());
        sendFirst(chat, pause.get());
        return;
      }
      failure.ifPresent(reason -> LOGGER.error("The message of {} is not sent: {}", entry.message, reason.reason()));
      if (!closed) {
        sendNext(chat);
      }
    }
  }

  /**
   * Nothing may be thrown from here: the message would stay the first one of its chat for good and hold up all the next.
   */
  private Optional<Failure> sendOnce(TelegramMessage message) {
    try {
      return renew(message).flatMap(sender);
    } catch (RuntimeException | Error e) {
      LOGGER.error("The message of {} is not sent", message, e);
      return Optional.empty();
    }
  }

  /**
   * A message of a rule that cannot be read now is sent as it was built. One that goes to another chat by now does not wait
   * for the messages of that chat.
   */
  private Optional<TelegramMessage> renew(TelegramMessage message) {
    try {
      Optional<TelegramMessage> renewed = renewal.apply(message);
      if (renewed.isEmpty()) {
        LOGGER.info("The message of {} is not sent: the rule has been changed and does not send it any more", message);
      }
      return renewed;
    } catch (RuntimeException e) {
      LOGGER.warn("The rule of the message of {} is not read again", message, e);
      return Optional.of(message);
    }
  }

  private void sendNext(String chat) {
    Queue<Entry> messages = chats.get(chat);
    messages.remove();
    if (messages.isEmpty()) {
      chats.remove(chat);
    } else {
      sendFirst(chat, Duration.ZERO);
    }
  }

  /**
   * @return how long to wait before the message is sent again, empty when it is given up
   */
  private Optional<Duration> getPause(Entry entry, Failure failure) {
    if (!failure.isWorthRepeating()) {
      return Optional.empty();
    }
    Duration pause = failure.pause();
    if (pause.isZero()) {
      pause = FIRST_PAUSE.multipliedBy(1L << Math.min(entry.attempts - 1, 10));
      pause = pause.compareTo(LONGEST_PAUSE) > 0 ? LONGEST_PAUSE : pause;
    }
    Duration age = Duration.ofNanos(time.getAsLong() - entry.added);
    return pause.compareTo(LIMIT.minus(age)) > 0 ? Optional.empty() : Optional.of(pause);
  }

  private static void logStopped(TelegramMessage message) {
    LOGGER.error("The message of {} is not sent: the plugin is stopped", message);
  }

  private static class Entry {

    private final TelegramMessage message;
    private final long added;
    private int attempts;
    private boolean isOnItsWay;

    private Entry(TelegramMessage message, long added) {
      this.message = message;
      this.added = added;
    }
  }
}
