package com.epam.reportportal.extension.telegram.event.launch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.TestLaunches;
import com.epam.reportportal.extension.telegram.TestMessages;
import com.epam.reportportal.extension.telegram.TestRules;
import com.epam.reportportal.extension.telegram.TestSecrets;
import com.epam.reportportal.extension.telegram.launch.ReportedLaunch;
import com.epam.reportportal.extension.telegram.message.MessageBuilder;
import com.epam.reportportal.extension.telegram.rule.TelegramRule;
import com.epam.reportportal.extension.telegram.sender.RuleAddresses;
import com.epam.reportportal.extension.telegram.sender.TelegramMessage;
import com.epam.ta.reportportal.entity.launch.Launch;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.hibernate.exception.JDBCConnectionException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.transaction.TransactionSystemException;

class AutomaticReportsTest {

  private RuntimeException error;

  /**
   * Telegram refuses a message that has only tags.
   */
  @Test
  void isNotBuiltWithoutText() {
    assertTrue(build("ok").isPresent());
    for (String template : List.of("{#newFailures}New{/newFailures}", "<b>{#newFailures}New{/newFailures}</b> ",
        "<a href=\"{link}\">{description}</a>")) {
      assertEquals(Optional.empty(), build(template), template);
    }
  }

  /**
   * An error of a rule removes only its own message. Without the database no message can be built.
   */
  @Test
  void passesOnErrorsThatMayPassOnly() {
    for (RuntimeException failure : List.of(new IllegalStateException(), new EmptyResultDataAccessException(1))) {
      error = failure;
      assertEquals(Optional.empty(), build("{owner}"));
    }
    for (RuntimeException failure : List.of(new DataAccessResourceFailureException(""), new TransactionSystemException(""),
        new JDBCConnectionException("", null))) {
      error = failure;
      assertThrows(failure.getClass(), () -> build("{owner}"));
    }
  }

  private Optional<TelegramMessage> build(String template) {
    TelegramRule rule = new TelegramRule(TestRules.rule(7, "nightly", Map.of("messageTemplate", template)));
    MessageBuilder builder = new MessageBuilder(TestMessages.TEMPLATES, (id, attributes) -> Optional.empty(), id -> {
      throw error;
    });
    Launch launch = TestLaunches.launch(8);
    launch.setUserId(1L);
    return new AutomaticReports(null, null, builder, new RuleAddresses(TestSecrets.SECRETS), null).build(rule,
        new ReportedLaunch("demo", launch, "https://rp.example/8"));
  }
}
