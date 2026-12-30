package com.epam.reportportal.extension.telegram.sender;

import com.epam.reportportal.extension.telegram.rule.RuleSettings;
import com.epam.reportportal.extension.telegram.sender.SendingTurns.Limit;
import com.epam.reportportal.extension.telegram.utils.LogText;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.LongSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Sends messages to Telegram and stores the ids of those that may get a reply.
 */
public class TelegramSender {

  private static final Logger LOGGER = LoggerFactory.getLogger(TelegramSender.class);

  /**
   * ReportPortal has 27 connections to the database by default. The threads of the plugin may use 12 of them, and most of
   * the rest is left for ReportPortal.
   */
  private static final Limit SENDING_COMMANDS = new Limit(4, 3);
  private static final Limit COMMANDS = new Limit(10, 8);
  private static final Duration PATIENCE = Duration.ofSeconds(5);
  private static final Failure BUSY = Failure.ofFinal("Too many messages are being sent now, this one is not sent: "
      + "try again in a minute");

  /**
   * The time for all the messages of one command.
   */
  private static final Duration LIMIT = Duration.ofSeconds(40);
  /**
   * With less time left the next message is not tried. A request that is broken off leaves it unclear whether the message is
   * in the chat.
   */
  private static final Duration LEAST = Duration.ofSeconds(5);
  private static final Failure LATE = Failure.ofFinal("The time is over, because Telegram is slow. This message is not "
      + "sent: try again in a minute");

  private final TelegramApi telegram;
  private final SentMessages sentMessages;
  private final SendingTurns turns;
  private final LongSupplier time;

  private interface Request {

    void make() throws NotSentException;
  }

  /**
   * Sends one message, in the time the given API has.
   */
  private interface Sending {

    Optional<Failure> make(TelegramApi telegram, TelegramMessage message);
  }

  public TelegramSender(TelegramApi telegram, SentMessages sentMessages) {
    this(telegram, sentMessages, new SendingTurns(SENDING_COMMANDS, COMMANDS, PATIENCE),
        System::nanoTime);
  }

  /**
   * @param time gives nanoseconds, like {@link System#nanoTime()}
   */
  TelegramSender(TelegramApi telegram, SentMessages sentMessages, SendingTurns turns, LongSupplier time) {
    this.telegram = telegram;
    this.sentMessages = sentMessages;
    this.turns = turns;
    this.time = time;
  }

  /**
   * Sends a message once.
   *
   * @return the failure, empty when the message is sent
   */
  public Optional<Failure> send(TelegramMessage message) {
    Map<TelegramMessage, Long> sent = new LinkedHashMap<>();
    Optional<Failure> failure = send(telegram, message, sent);
    sentMessages.remember(sent);
    return failure;
  }

  /**
   * Sends messages one after another, each once. The ids are stored together after the last message: a written row is locked
   * until the end of the transaction, and Telegram may be slow.
   *
   * @return the results in the same order. When Telegram cannot be reached, the remaining messages are not tried and get the
   *     same failure. They are not tried either when the time is over. When too many commands are sending, no
   *     message is tried
   */
  public List<Outcome> sendAll(List<TelegramMessage> messages) {
    Map<TelegramMessage, Long> sent = new LinkedHashMap<>();
    List<Outcome> outcomes = attemptAll(messages, (api, message) -> send(api, message, sent));
    sentMessages.remember(sent);
    return outcomes;
  }

  /**
   * Sends replies one after another, each once. A message without an earlier message to reply to is sent as an ordinary one.
   *
   * @return as {@link #sendAll}
   */
  public List<Outcome> replyAll(List<TelegramMessage> messages) {
    return attemptAll(messages, this::reply);
  }

  private List<Outcome> attemptAll(List<TelegramMessage> messages, Sending sending) {
    return messages.isEmpty() ? List.of() : turns.take(messages.get(0).launch().projectId(),
        () -> attemptInTime(messages, sending),
        () -> messages.stream().map(message -> createOutcome(message, Optional.of(BUSY))).toList());
  }

  private List<Outcome> attemptInTime(List<TelegramMessage> messages, Sending sending) {
    long start = time.getAsLong();
    List<Outcome> outcomes = new ArrayList<>();
    Optional<Failure> stop = Optional.empty();
    for (TelegramMessage message : messages) {
      Duration left = LIMIT.minusNanos(time.getAsLong() - start);
      if (stop.isEmpty() && left.compareTo(LEAST) < 0) {
        stop = Optional.of(LATE);
      }
      Outcome outcome = createOutcome(message, stop.isPresent() ? stop : sending.make(telegram.within(left), message));
      outcomes.add(outcome);
      stop = stop.or(() -> outcome.failure().filter(Failure::stopsOtherMessages));
    }
    return outcomes;
  }

  private static Outcome createOutcome(TelegramMessage message, Optional<Failure> failure) {
    failure.ifPresent(reason -> LOGGER.error("The message of {} is not sent: {}", message,
        LogText.toLine(reason.reason())));
    return new Outcome(message, failure);
  }

  /**
   * @param sent receives the id of the message when it may get a reply
   */
  private Optional<Failure> send(TelegramApi api, TelegramMessage message, Map<TelegramMessage, Long> sent) {
    RuleSettings settings = message.settings();
    return attempt(message, () -> {
      long id = api.sendMessage(settings.address(), message.text(), settings.options());
      if (id != 0 && message.ruleId() != null && settings.content().triage().isOn()) {
        sent.put(message, id);
      }
    });
  }

  private Optional<Failure> reply(TelegramApi api, TelegramMessage message) {
    RuleSettings settings = message.settings();
    return attempt(message, () -> {
      Optional<Long> replied = message.ruleId() == null ? Optional.empty() : sentMessages.find(message);
      if (replied.isPresent()) {
        api.sendReply(replied.get(), settings.address(), message.text(), settings.options());
      } else {
        api.sendMessage(settings.address(), message.text(), settings.options());
      }
    });
  }

  /**
   * Checks the address first. A rule created on the Notifications page of ReportPortal has no token and no chat yet.
   */
  private static Optional<Failure> attempt(TelegramMessage message, Request request) {
    List<String> gaps = message.settings().address().findGaps();
    if (!gaps.isEmpty()) {
      return Optional.of(Failure.ofFinal(String.join("; ", gaps)));
    }
    try {
      request.make();
      return Optional.empty();
    } catch (NotSentException e) {
      return Optional.of(e.getFailure());
    }
  }
}
