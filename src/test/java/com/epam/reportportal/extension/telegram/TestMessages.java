package com.epam.reportportal.extension.telegram;

import com.epam.reportportal.extension.telegram.comparison.LaunchComparison;
import com.epam.reportportal.extension.telegram.launch.FinishedLaunch;
import com.epam.reportportal.extension.telegram.message.DefaultTemplates;
import com.epam.reportportal.extension.telegram.message.MessageBuilder;
import com.epam.reportportal.extension.telegram.rule.RuleDetails;
import com.epam.reportportal.extension.telegram.sender.MessageQueue.Report;
import com.epam.reportportal.extension.telegram.sender.SentMessages;
import com.epam.reportportal.extension.telegram.sender.TelegramMessage;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Messages that are ready to send, and a builder of messages with the default templates.
 */
public final class TestMessages {

  public static final DefaultTemplates TEMPLATES = new DefaultTemplates(Path.of("src/main/resources/message-template"));

  /** The only plugin that sends a message, and nobody asks how it has ended. */
  public static final Report ALWAYS = new Report() {
    @Override
    public boolean isWanted() {
      return true;
    }

    @Override
    public void settle() {
    }
  };

  private TestMessages() {
  }

  /**
   * @param comparator gets the id of a launch and the attributes to compare by
   */
  public static MessageBuilder builder(BiFunction<Long, List<String>, Optional<LaunchComparison>> comparator) {
    return new MessageBuilder(TEMPLATES, comparator, id -> Optional.empty());
  }

  /**
   * A message of rule 7 about launch 5.
   *
   * @param details the settings of the rule, not encrypted
   */
  public static TelegramMessage message(String rule, Map<String, Object> details, String text) {
    return message(7, rule, 5, details, text);
  }

  public static TelegramMessage message(long ruleId, String rule, long launchId, Map<String, Object> details, String text) {
    return new TelegramMessage(new FinishedLaunch(1L, launchId, Instant.EPOCH), ruleId, rule,
        RuleDetails.read(details), text);
  }

  /**
   * Stores nothing and has no database. It is enough when no message may get a reply.
   */
  public static SentMessages nothingToRemember() {
    return new SentMessages(new DriverManagerDataSource(), TransactionOperations.withoutTransaction(),
        TestSecrets.SECRETS::createMark);
  }

  /**
   * Keeps the ids of the sent messages in a map instead of the database.
   *
   * @param ids the keys are the texts of {@link TelegramMessage#toString}
   */
  public static SentMessages sentMessages(Map<String, Long> ids) {
    return new SentMessages(new DriverManagerDataSource(), TransactionOperations.withoutTransaction(),
        TestSecrets.SECRETS::createMark) {
      @Override
      public void remember(Map<TelegramMessage, Long> sent) {
        sent.forEach((message, id) -> ids.put(message.toString(), id));
      }

      @Override
      public Optional<Long> find(TelegramMessage message) {
        return Optional.ofNullable(ids.get(message.toString()));
      }
    };
  }
}
