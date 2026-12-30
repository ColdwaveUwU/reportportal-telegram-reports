package com.epam.reportportal.extension.telegram.sender;

import com.epam.reportportal.extension.telegram.utils.LogText;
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
 * Sends automatic messages one after another and retries the failed ones. Messages of one project in one chat keep their
 * order, so a retry holds back the later ones. Different chats do not wait for each other. Different projects do not wait
 * either, even in the same chat: anybody can name a chat in a rule, and that must not hold up the reports of others.
 */
public class MessageQueue {

  private static final Logger LOGGER = LoggerFactory.getLogger(MessageQueue.class);

  private final Function<TelegramMessage, Optional<TelegramMessage>> renewal;
  private final Function<TelegramMessage, Optional<Failure>> sender;
  private final ScheduledExecutorService executor;
  private final LongSupplier time;
  /**
   * The messages by their projects and chats. The first one of each is being sent or waits for a retry.
   */
  private final Map<String, Queue<Entry>> chats = new HashMap<>();
  private boolean closed;

  /**
   * What the message is a part of.
   */
  public interface Report {

    /**
     * Asked just before the message is sent.
     */
    boolean isWanted();

    /**
     * The message needs nothing more: Telegram has accepted it, or it will never be sent. It is not called for a message
     * that is given up because the plugin is stopped.
     */
    void settle();
  }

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

  public synchronized void add(TelegramMessage message, Report report) {
    if (closed) {
      logStopped(message);
      return;
    }
    String chat = message.launch().projectId() + " " + message.settings().address().chat();
    Queue<Entry> messages = chats.computeIfAbsent(chat, key -> new ArrayDeque<>());
    messages.add(new Entry(message, report, time.getAsLong()));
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
    Optional<Failure> failure = sendOnce(entry);
    if (finish(chat, entry, failure)) {
      entry.report.settle();
    }
  }

  /**
   * @return whether the message needs nothing more
   */
  private synchronized boolean finish(String chat, Entry entry, Optional<Failure> failure) {
    entry.isOnItsWay = false;
    entry.attempts++;
    if (closed) {
      failure.ifPresent(reason -> LOGGER.error("The message of {} is not sent: {}", entry.message,
          LogText.toLine(reason.reason())));
      return !entry.isLeft && failure.filter(Failure::isWorthRepeating).isEmpty();
    }
    Optional<Duration> pause = failure.flatMap(reason -> getPause(entry, reason));
    if (pause.isPresent()) {
      LOGGER.warn("The message of {} is not sent yet, the next try is in {} s: {}", entry.message,
          pause.get().toSeconds(), LogText.toLine(failure.get().reason()));
      sendFirst(chat, pause.get());
      return false;
    }
    failure.ifPresent(reason -> LOGGER.error("The message of {} is not sent: {}", entry.message,
        LogText.toLine(reason.reason())));
    sendNext(chat);
    return !entry.isLeft;
  }

  /**
   * Catches any error, otherwise the message would stay first in its chat and block all the next ones.
   *
   * <p>After the plugin is stopped an error is expected. ReportPortal has closed the plugin file, so classes that are not
   * loaded yet cannot be found.
   */
  private Optional<Failure> sendOnce(Entry entry) {
    try {
      if (!isWanted(entry)) {
        entry.isLeft = true;
        LOGGER.info("The message of {} is not sent: another server sends it", entry.message);
        return Optional.empty();
      }
      return renew(entry.message).flatMap(sender);
    } catch (RuntimeException | Error e) {
      if (isClosed()) {
        entry.isLeft = true;
        LOGGER.warn("The plugin is stopped before the answer about the message of {}: the message may be in the chat",
            entry.message);
      } else {
        LOGGER.error("The message of {} is not sent", entry.message, e);
      }
      return Optional.empty();
    }
  }

  /**
   * While the database is down, nobody can take the message away, so it is sent.
   */
  private static boolean isWanted(Entry entry) {
    try {
      return entry.report.isWanted();
    } catch (RuntimeException e) {
      LOGGER.warn("It is not known whether another server sends the message of {}", entry.message, e);
      return true;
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
    LOGGER.error("The message of {} is not sent yet: the plugin is stopped", message);
  }

  private static class Entry {

    private final TelegramMessage message;
    private final Report report;
    private final long added;
    private int attempts;
    private boolean isOnItsWay;
    /**
     * Another plugin goes on with the message: the one of another server, or the next start of this one.
     */
    private boolean isLeft;

    private Entry(TelegramMessage message, Report report, long added) {
      this.message = message;
      this.report = report;
      this.added = added;
    }
  }
}
