package com.epam.reportportal.extension.telegram.sender;

import com.epam.reportportal.extension.telegram.launch.EntityFinder;
import com.epam.reportportal.extension.telegram.launch.FinishedLaunch.Change;
import com.epam.reportportal.extension.telegram.rule.ProjectRules;
import com.epam.reportportal.extension.telegram.rule.TelegramRule;
import com.epam.ta.reportportal.entity.launch.Launch;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Reads the rule and the launch of a message again before sending. The message may have waited in the queue for a long time.
 */
public class MessageRenewal {

  private static final Logger LOGGER = LoggerFactory.getLogger(MessageRenewal.class);

  private final EntityFinder entities;
  private final RuleAddresses addresses;
  private final TransactionOperations transaction;

  /**
   * @param transaction a short read-only transaction
   */
  public MessageRenewal(EntityFinder entities, RuleAddresses addresses, TransactionOperations transaction) {
    this.entities = entities;
    this.addresses = addresses;
    this.transaction = transaction;
  }

  /**
   * When the launch has been deleted, nothing can be checked, so the message is sent.
   *
   * @return the message with the current chat, token and options of its rule. Empty when it must not be sent any more: the
   *     reason is in the log
   */
  public Optional<TelegramMessage> renew(TelegramMessage message) {
    return transaction.execute(status -> {
      Optional<Launch> launch = entities.findLaunch(message.launch().id());
      Optional<String> change = launch.flatMap(message.launch()::findChange).map(MessageRenewal::explain);
      Optional<TelegramMessage> renewed = change.isPresent() ? Optional.empty()
          : findRule(message, launch).map(rule -> addresses.address(rule, message.launch(), message.text()));
      if (renewed.isEmpty()) {
        LOGGER.info("The message of {} is not sent: {}", message,
            change.orElse("the rule has been changed and does not send it any more"));
      }
      return renewed;
    });
  }

  private static String explain(Change change) {
    return switch (change) {
      case MOVED_TO_DEBUG_MODE -> "the launch is in the debug mode now";
      case RUN_AGAIN -> "the launch is run again, and its new end has a message of its own";
    };
  }

  private Optional<TelegramRule> findRule(TelegramMessage message, Optional<Launch> launch) {
    return entities.findProject(message.launch().projectId()).stream()
        .flatMap(project -> new ProjectRules(project).getAutomatic().stream())
        .filter(rule -> rule.getId().equals(message.ruleId()) && launch.map(rule::fits).orElse(true)).findFirst();
  }
}
