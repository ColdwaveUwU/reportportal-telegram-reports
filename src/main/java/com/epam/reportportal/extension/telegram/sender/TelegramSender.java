package com.epam.reportportal.extension.telegram.sender;

import com.epam.reportportal.extension.telegram.rule.RuleSettings;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Sends messages to Telegram and stores the ids of those that may get a reply.
 */
public class TelegramSender {

  private static final Logger LOGGER = LoggerFactory.getLogger(TelegramSender.class);

  private final TelegramApi telegram;
  private final SentMessages sentMessages;

  private interface Request {

    void make() throws NotSentException;
  }

  public TelegramSender(TelegramApi telegram, SentMessages sentMessages) {
    this.telegram = telegram;
    this.sentMessages = sentMessages;
  }

  /**
   * Sends a message once.
   *
   * @return the failure, empty when the message is sent
   */
  public Optional<Failure> send(TelegramMessage message) {
    Map<TelegramMessage, Long> sent = new LinkedHashMap<>();
    Optional<Failure> failure = send(message, sent);
    sentMessages.remember(sent);
    return failure;
  }

  /**
   * Sends messages one after another, each once. The ids are stored together after the last message: a written row is locked
   * until the end of the transaction, and Telegram may be slow.
   *
   * @return the results in the same order. When Telegram cannot be reached, the remaining messages are not tried and get the
   *     same failure
   */
  public List<Outcome> sendAll(List<TelegramMessage> messages) {
    Map<TelegramMessage, Long> sent = new LinkedHashMap<>();
    List<Outcome> outcomes = attemptAll(messages, message -> send(message, sent));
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

  private static List<Outcome> attemptAll(List<TelegramMessage> messages,
      Function<TelegramMessage, Optional<Failure>> sending) {
    List<Outcome> outcomes = new ArrayList<>();
    Optional<Failure> stop = Optional.empty();
    for (TelegramMessage message : messages) {
      Optional<Failure> failure = stop.isPresent() ? stop : sending.apply(message);
      failure.ifPresent(reason -> LOGGER.error("The message of {} is not sent: {}", message, reason.reason()));
      outcomes.add(new Outcome(message, failure));
      stop = failure.filter(Failure::stopsOtherMessages);
    }
    return outcomes;
  }

  /**
   * @param sent receives the id of the message when it may get a reply
   */
  private Optional<Failure> send(TelegramMessage message, Map<TelegramMessage, Long> sent) {
    RuleSettings settings = message.settings();
    return attempt(message, () -> {
      long id = telegram.sendMessage(settings.address(), message.text(), settings.options());
      if (id != 0 && message.ruleId() != null && settings.content().triage().isOn()) {
        sent.put(message, id);
      }
    });
  }

  private Optional<Failure> reply(TelegramMessage message) {
    RuleSettings settings = message.settings();
    return attempt(message, () -> {
      Optional<Long> replied = message.ruleId() == null ? Optional.empty() : sentMessages.find(message);
      if (replied.isPresent()) {
        telegram.sendReply(replied.get(), settings.address(), message.text(), settings.options());
      } else {
        telegram.sendMessage(settings.address(), message.text(), settings.options());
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
