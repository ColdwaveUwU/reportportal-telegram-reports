package com.epam.reportportal.extension.telegram.sender;

import com.epam.reportportal.extension.telegram.utils.Repeats;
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
 * Sends automatic messages one after another and retries the failed ones. Messages of one chat keep their order, so a retry
 * holds back the later messages of the chat. Different chats do not wait for each other.
 */
public class MessageQueue {

  private static final Logger LOGGER = LoggerFactory.getLogger(MessageQueue.class);

  private final Function<TelegramMessage, Optional<TelegramMessage>> renewal;
  private final Function<TelegramMessage, Optional<Failure>> sender;
  private final ScheduledExecutorService executor;
  private final LongSupplier time;
  /**
   * The first message of every chat is being sent or waits for a retry.
   */
  private final Map<String, Queue<Entry>> chats = new HashMap<>();
  private boolean closed;

  /**
   * @param renewal gives the current version of a message when its turn comes: the message may be old by then. It returns
   *                empty when the message must not be sent any more, and logs the reason
   * @param sender  sends a message once and returns the failure, if any
   * @param time    gives nanoseconds, like {@link System#nanoTime()}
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
    String chat = message.settings().address().chat();
    Queue<Entry> messages = chats.computeIfAbsent(chat, key -> new ArrayDeque<>());
    messages.add(new Entry(message, time.getAsLong()));
    if (messages.size() == 1) {
      sendFirst(chat, Duration.ZERO);
    }
  }

  /**
   * Gives up the messages that are not sent yet. A message that is on its way to Telegram may still arrive.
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
   * Catches any error, otherwise the message would stay first in its chat and block all the next ones.
   *
   * <p>After the plugin is stopped an error is expected. ReportPortal has closed the plugin file, so classes that are not
   * loaded yet cannot be found.
   */
  private Optional<Failure> sendOnce(TelegramMessage message) {
    try {
      return renew(message).flatMap(sender);
    } catch (RuntimeException | Error e) {
      if (isClosed()) {
        LOGGER.warn("The plugin is stopped before the answer about the message of {}: the message may be in the chat",
            message);
      } else {
        LOGGER.error("The message of {} is not sent", message, e);
      }
      return Optional.empty();
    }
  }

  private synchronized boolean isClosed() {
    return closed;
  }

  /**
   * When the rule cannot be read now, the message is sent as it was built. The rule may have another chat now. Such a
   * message does not wait for the queue of the new chat.
   */
  private Optional<TelegramMessage> renew(TelegramMessage message) {
    try {
      return renewal.apply(message);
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
   * @return the pause before the retry, empty when there are no more retries
   */
  private Optional<Duration> getPause(Entry entry, Failure failure) {
    if (!failure.isWorthRepeating()) {
      return Optional.empty();
    }
    Duration age = Duration.ofNanos(time.getAsLong() - entry.added);
    return failure.pause().isZero() ? Repeats.findPause(entry.attempts, age)
        : Repeats.keepWithinLimit(failure.pause(), age);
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
