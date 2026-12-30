package com.epam.reportportal.extension.telegram.event.launch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ch.qos.logback.classic.Level;
import com.epam.reportportal.extension.telegram.TestLaunches;
import com.epam.reportportal.extension.telegram.TestLog;
import com.epam.reportportal.extension.telegram.TestMessages;
import com.epam.reportportal.extension.telegram.TestRules;
import com.epam.reportportal.extension.telegram.TestSecrets;
import com.epam.reportportal.extension.telegram.launch.ReportedLaunch;
import com.epam.reportportal.extension.telegram.message.MessageBuilder;
import com.epam.reportportal.extension.telegram.rule.SendCases;
import com.epam.reportportal.extension.telegram.rule.TelegramRule;
import com.epam.reportportal.extension.telegram.sender.RuleAddresses;
import com.epam.reportportal.extension.telegram.sender.TelegramMessage;
import com.epam.reportportal.extension.telegram.template.TelegramHtml;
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

  private Throwable error;
  private String description;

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

  /**
   * The settings of one rule may take all the memory or the stack. A class that cannot be loaded means that the plugin is
   * broken: the launch is left to its next start.
   */
  @Test
  void passesOnErrorsThatConcernEveryRule() {
    for (Error failure : List.of(new StackOverflowError(), new OutOfMemoryError(), new AssertionError())) {
      error = failure;
      try (TestLog log = new TestLog(AutomaticReports.class)) {
        assertEquals(Optional.empty(), build("{owner}"));
        assertEquals(List.of("The message of rule 'nightly' for launch 8 is not built"), log.getMessages(Level.ERROR));
      }
    }
    for (Error failure : List.of(new NoClassDefFoundError(), new InternalError())) {
      error = failure;
      assertThrows(failure.getClass(), () -> build("{owner}"));
    }
  }

  /**
   * A rule that has nothing to say is silent, but a mistake in it must not go unnoticed.
   */
  @Test
  void namesMistakeOfEmptyMessage() {
    try (TestLog log = new TestLog(AutomaticReports.class)) {
      build("{#newFailures}New{/newFailures}");
      assertEquals(List.of(), log.getMessages());
      build("x".repeat(20_001));
      assertEquals(List.of("The message of rule 'nightly' for launch 8 is not sent, it is empty: the template is longer "
          + "than 20000 characters"), log.getMessages());
    }
  }

  /**
   * An automatic message is sent also when it has a problem, and its beginning is better than nothing.
   */
  @Test
  void sendsBeginningOfEndlessMessage() {
    description = "\"".repeat(2000);
    String text = build("Failed: " + "{description|9999}".repeat(1100)).orElseThrow().text();
    assertTrue(text.startsWith("Failed: &quot;&quot;") && text.endsWith("…"), text);
    assertTrue(TelegramHtml.isShortEnough(text));
  }

  /**
   * The names, the conditions and the templates come from users, and they may have several lines.
   */
  @Test
  void addsNoLinesToLog() {
    error = new IllegalStateException();
    Map<String, Object> wrong = Map.of("messageTemplate", "ok", "condition", "{owner\nwrong} > 1");
    try (TestLog log = new TestLog(AutomaticReports.class)) {
      build("nightly\nforged", Map.of("messageTemplate", "{owner}"));
      assertTrue(build("nightly\nforged", wrong).isPresent());
      assertEquals("The message of rule 'nightly forged' for launch 8 is not built", log.getMessages().get(0));
      String mistake = log.getMessages().get(1);
      assertTrue(mistake.startsWith("The condition of rule 'nightly forged' is left out for launch 8: "), mistake);
      assertTrue(mistake.contains("wrong") && !mistake.contains("\n"), mistake);
    }
  }

  private Optional<TelegramMessage> build(String template) {
    return build("nightly", Map.of("messageTemplate", template));
  }

  private Optional<TelegramMessage> build(String name, Map<String, Object> details) {
    TelegramRule rule = new TelegramRule(TestRules.rule(7, name, details));
    MessageBuilder builder = new MessageBuilder(TestMessages.TEMPLATES, (id, attributes) -> Optional.empty(), id -> {
      if (error instanceof Error failure) {
        throw failure;
      }
      throw (RuntimeException) error;
    });
    Launch launch = TestLaunches.launch(8);
    launch.setUserId(1L);
    launch.setDescription(description);
    return new AutomaticReports(null, new SendCases(null), builder, new RuleAddresses(TestSecrets.SECRETS), null).build(rule,
        new ReportedLaunch("demo", launch, "https://rp.example/8"));
  }
}
