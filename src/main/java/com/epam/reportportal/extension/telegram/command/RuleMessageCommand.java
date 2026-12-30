package com.epam.reportportal.extension.telegram.command;

import com.epam.reportportal.extension.CommonPluginCommand;
import com.epam.reportportal.extension.telegram.launch.FinishedLaunch;
import com.epam.reportportal.extension.telegram.message.LaunchMessage;
import com.epam.reportportal.extension.telegram.message.MessageBuilder;
import com.epam.reportportal.extension.telegram.rule.RuleSecrets.UnreadableException;
import com.epam.reportportal.extension.telegram.rule.TelegramRule;
import com.epam.reportportal.extension.telegram.sender.Outcome;
import com.epam.reportportal.extension.telegram.sender.RuleAddresses;
import com.epam.reportportal.extension.telegram.sender.RuleAddresses.ReadChat;
import com.epam.reportportal.extension.telegram.sender.TelegramMessage;
import com.epam.reportportal.extension.telegram.sender.TelegramSender;
import com.epam.reportportal.extension.telegram.utils.LogText;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Optional;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Sends messages by the rules at once, or shows what it would send. The command uses the chosen rule, or every enabled rule
 * that fits the launch.
 */
abstract class RuleMessageCommand implements CommonPluginCommand<Map<String, Object>> {

  private static final Logger LOGGER = LoggerFactory.getLogger(RuleMessageCommand.class);

  protected final MessageBuilder messageBuilder;
  protected final TelegramSender sender;
  private final Rights rights;
  private final MessageRequests requests;
  private final RuleAddresses addresses;

  /**
   * A message of one rule, ready to send or not.
   *
   * @param message empty when the message must not be sent
   * @param problem why it must not be sent, empty when it is ready
   */
  private record Draft(String rule, Optional<TelegramMessage> message, String problem) {

  }

  RuleMessageCommand(Rights rights, MessageRequests requests, RuleAddresses addresses, MessageBuilder messageBuilder,
      TelegramSender sender) {
    this.rights = rights;
    this.requests = requests;
    this.addresses = addresses;
    this.messageBuilder = messageBuilder;
    this.sender = sender;
  }

  /**
   * @return which rules the command may use
   */
  abstract RuleChoice getChoice();

  abstract LaunchMessage build(MessageRequest request, TelegramRule rule);

  /**
   * Sends each message once, without retries: the user waits for the answer.
   */
  abstract List<Outcome> send(List<TelegramMessage> messages);

  /**
   * @param given {@code launchId}; optional: {@code ruleId}, {@code launchLink}, {@code text} - sent instead of the message
   *              of the rule, {@code preview} - send nothing, {@code draft} - a rule that is not saved, with
   *              {@code ruleName} and {@code ruleDetails}: used in place of the saved rules, by those who may change them
   * @return {@code sent} - the names of the rules; {@code failed} - the reasons by the names of the rules; with
   *     {@code preview} only {@code messages} - the text and the chat of each rule
   */
  @Override
  public final Map<String, Object> executeCommand(Map<String, Object> given) {
    CommandParams params = new CommandParams(given);
    rights.checkMaySendReports(params.getProjectId());
    if (params.hasDraft()) {
      /* A draft has any chat and any bot, as a saved rule of a manager may have. */
      rights.checkMayChangeRules(params.getProjectId());
    }
    ChatDisclosure disclosure = new ChatDisclosure(rights.mayChangeRules(params.getProjectId()));
    if (params.isPreview()) {
      return Map.of("messages", requests.read(params, getChoice(), request -> request.rules().stream()
          .map(rule -> preview(request, rule, disclosure)).toList()));
    }
    List<Draft> drafts = requests.read(params, getChoice(), request -> request.rules().stream()
        .map(rule -> draft(request, rule)).toList());
    List<Outcome> outcomes = send(drafts.stream().flatMap(draft -> draft.message().stream()).toList());
    outcomes.stream().filter(outcome -> outcome.failure().isEmpty()).forEach(outcome -> logSent(outcome.message(), params));
    return answer(drafts, outcomes, disclosure);
  }

  /**
   * A member can send any text by the bot of a rule, so the log must say who has done it.
   */
  private void logSent(TelegramMessage message, CommandParams params) {
    List<String> own = Stream.of(Map.entry("text", params.getMessageText()), Map.entry("template", params.getTemplate()),
        Map.entry("link", params.getLaunchLink())).filter(given -> !given.getValue().isBlank()).map(Entry::getKey).toList();
    LOGGER.info("The message of {} is sent by user '{}': {}, project '{}', rule id {}, own parameters {}", message,
        LogText.toLine(rights.getLogin()), getName(), LogText.toLine(params.getProjectName()), message.ruleId(), own);
  }

  private Map<String, Object> preview(MessageRequest request, TelegramRule rule, ChatDisclosure disclosure) {
    LaunchMessage message = build(request, rule);
    ReadChat read = addresses.readChat(rule, request.reported().launch().getProjectId());
    List<String> problems = new ArrayList<>(message.problems());
    problems.addAll(read.problems());
    return Map.of("rule", rule.getName(), "chat", disclosure.show(read.chat(), rule.getSettings().address().chat()),
        "message", message.text(), "problems", problems);
  }

  /**
   * An error in one rule does not stop the other rules. So does a lack of memory or of stack: the settings of the rule may
   * have caused it.
   */
  private Draft draft(MessageRequest request, TelegramRule rule) {
    try {
      LaunchMessage message = build(request, rule);
      if (!message.problems().isEmpty()) {
        return new Draft(rule.getName(), Optional.empty(), String.join("; ", message.problems()));
      }
      return new Draft(rule.getName(), Optional.of(addresses.address(rule,
          FinishedLaunch.of(request.reported().launch()), message.text())), "");
    } catch (UnreadableException e) {
      return new Draft(rule.getName(), Optional.empty(), e.getMessage());
    } catch (RuntimeException | OutOfMemoryError | StackOverflowError e) {
      LOGGER.error("The message of rule '{}' for launch {} is not built", LogText.toLine(rule.getName()),
          request.reported().launch().getId(), e);
      return new Draft(rule.getName(), Optional.empty(), e.getClass().getSimpleName());
    }
  }

  private static Map<String, Object> answer(List<Draft> drafts, List<Outcome> outcomes, ChatDisclosure disclosure) {
    List<String> sent = new ArrayList<>();
    Map<String, String> failed = new LinkedHashMap<>();
    drafts.stream().filter(draft -> draft.message().isEmpty()).forEach(draft -> failed.put(draft.rule(), draft.problem()));
    outcomes.forEach(outcome -> outcome.failure().ifPresentOrElse(
        reason -> failed.put(outcome.message().rule(),
            disclosure.hideIn(reason.reason(), outcome.message().settings().address().chat())),
        () -> sent.add(outcome.message().rule())));
    return Map.of("sent", sent, "failed", failed);
  }
}
