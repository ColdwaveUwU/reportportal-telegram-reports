package com.epam.reportportal.extension.telegram.event.launch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.event.LaunchFinishedPluginEvent;
import com.epam.reportportal.extension.telegram.ManualExecutor;
import com.epam.reportportal.extension.telegram.TestLog;
import com.epam.reportportal.extension.telegram.analysis.StoppedLaunches;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison.FailedTest;
import com.epam.ta.reportportal.entity.enums.SendCase;
import com.epam.ta.reportportal.entity.enums.StatusEnum;
import com.epam.ta.reportportal.entity.launch.Launch;
import com.epam.ta.reportportal.entity.project.email.SenderCase;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionOperations;

class TelegramLaunchFinishEventListenerTest extends ListenerFixture {

  @Test
  void sendsDefaultMessageWithoutTemplate() {
    finishLaunch(rule("plain", "1", null), rule("blank", "2", "  \n"));

    assertEquals(2, sent.size());
    String text = text(0);
    assertTrue(text.startsWith("<b>LAUNCH FINISHED:</b>\n<a href=\"" + LINK + "\">Desktop &lt;Tests&gt;#35</a>\n"), text);
    assertTrue(text.contains("[branch:v10.0.5.55]"), text);
    assertTrue(text.contains("<b>Description:</b>\nA &amp; &quot;B&quot;\n"), text);
    assertTrue(text.contains("FAILED: 346\n"), text);
    assertFalse(text.contains("{"), text);
    assertEquals(text, text(1));
  }

  /**
   * An old rule does not have this setting.
   */
  @Test
  void leavesOutRulesSentOnlyByHand() {
    SenderCase old = rule("old", "1", "old");
    old.getRuleDetails().getOptions().remove("automatic");
    finishLaunch(old, rule("by hand", "2", "by hand", Map.of("automatic", false)), rule("automatic", "3", "automatic"));
    assertEquals(List.of("automatic"), sent.stream().map(body -> body.get("text")).toList());

    autoAnalysis = true;
    finishLaunch(old);
    assertEquals(0, afterAnalysis.size(), "nothing is waited for");
  }

  @Test
  void leavesOutRulesOfOtherPlugins() {
    SenderCase slack = rule("slack", "1", "slack");
    slack.setType("slack");
    finishLaunch(slack, rule("telegram", "2", "telegram"));
    assertEquals(List.of("telegram"), sent.stream().map(body -> body.get("text")).toList());
  }

  /**
   * A launch has no tests when it was stopped before the first one.
   */
  @Test
  void sendsByChoiceOfReportPortalOfLaunchWithoutTests() {
    launch.setStatus(StatusEnum.STOPPED);
    launch.setStatistics(Set.of());
    launch.setAttributes(Set.of());
    SenderCase failing = rule("failing", "1", "failing");
    failing.setSendCase(SendCase.MORE_10);
    finishLaunch(failing, rule("always", "2", "{status}"));
    assertEquals(List.of("STOPPED"), sent.stream().map(body -> body.get("text")).toList());
  }

  /**
   * A project created after the plugin was loaded has no switch.
   */
  @Test
  void sendsWhenProjectHasNoSwitch() {
    telegramSwitch = null;
    finishLaunch(rule("new project", "1", "ok"));
    assertEquals(1, sent.size());

    telegramSwitch = "false";
    finishLaunch(rule("switched off", "1", "ok"));
    assertEquals(1, sent.size());
  }

  @Test
  void leavesThreadOfReportPortalAtOnce() {
    AtomicInteger asked = new AtomicInteger();
    TransactionOperations transaction = new TransactionOperations() {
      @Override
      public <T> T execute(TransactionCallback<T> action) {
        asked.incrementAndGet();
        return null;
      }
    };
    new TelegramLaunchFinishEventListener(new AutomaticReports(null, null, null, null, transaction), waiter(), null,
        new LaunchTasks(executor, executor::getTime, new StoppedLaunches()), noJournal())
        .onApplicationEvent(new LaunchFinishedPluginEvent(73348L, 1L, LINK));
    assertEquals(0, asked.get());
    executor.run();
    assertEquals(1, asked.get());
  }

  @Test
  void namesLaunchesThatNoThreadWasFreeFor() {
    try (TestLog log = new TestLog(StoppedLaunches.class)) {
      AtomicBoolean isStopped = new AtomicBoolean();
      ManualExecutor threads = new ManualExecutor() {
        @Override
        public ScheduledFuture<?> schedule(Runnable action, long delay, TimeUnit unit) {
          if (isStopped.get()) {
            throw new RejectedExecutionException();
          }
          return super.schedule(action, delay, unit);
        }
      };
      TelegramLaunchFinishEventListener listener = new TelegramLaunchFinishEventListener(null, null, null,
          new LaunchTasks(threads, threads::getTime, new StoppedLaunches()), noJournal());
      LongStream.of(1, 2).forEach(id -> listener.onApplicationEvent(new LaunchFinishedPluginEvent(id, 1L, LINK)));
      assertEquals(List.of(), log.getMessages());

      listener.close();
      isStopped.set(true);
      listener.onApplicationEvent(new LaunchFinishedPluginEvent(3L, 1L, LINK));
      assertEquals(LongStream.of(1, 2, 3)
          .mapToObj(id -> "The messages of launch " + id + " are not sent yet: the plugin is stopped").toList(),
          log.getMessages().stream().sorted().toList());
    }
  }

  @Test
  void doesNotWaitWithoutRules() {
    autoAnalysis = true;
    finishLaunch();
    assertEquals(0, afterAnalysis.size());

    SenderCase another = rule("another launch", "1", "x");
    another.setLaunchNames(Set.of("Mobile Tests"));
    finishLaunch(another);
    assertEquals(0, afterAnalysis.size());
  }

  @Test
  void keepsOrderOfRules() {
    SenderCase first = rule("first", "1", "x");
    SenderCase second = rule("second", "2", "x");
    finishLaunch(second, first);
    assertEquals(List.of("1", "2"), sent.stream().map(body -> body.get("chat_id")).toList());
  }

  @Test
  void sendsEveryRuleItsOwnMessage() {
    finishLaunch(
        rule("short", "1", "{status.icon} {project}: {statistics$executions$failed}/{statistics$executions$total}, "
            + "{passingRate}, {duration}"),
        rule("bugs", "2", "{attributes.branch} known {statistics$defects$product_bug$pb_known}"
            + "[, skipped {statistics$executions$skipped?}][, bugs {statistics$defects$product_bug$total?}]\n"
            + "to investigate {statistics$defects$to_investigate$total?}"));

    assertEquals("\u274C demo: 346/15184, 97.7%, 1h 27m", text(0));
    assertEquals("v10.0.5.55 known 251, bugs 342", text(1));
    assertEquals(List.of("1", "2"), sent.stream().map(body -> body.get("chat_id")).toList());
  }

  @Test
  void sendsOnlyWhenConditionIsMet() {
    try (TestLog log = new TestLog(AutomaticReports.class)) {
      finishLaunch(rule("met", "1", "met", Map.of("condition", "{passingRate} < 98 and {attributes.branch} = v10*")),
          rule("not met", "2", "not met", Map.of("condition", "{passingRate} < 95")),
          rule("not understood", "3", "not understood", Map.of("condition", "{passed} <")),
          rule("nothing to say", "4", "{#statistics$executions$skipped}Skipped{/statistics$executions$skipped}"));

      assertEquals(List.of("met", "not understood"), sent.stream().map(body -> body.get("text")).toList());

      assertEquals(List.of("The condition of rule 'not understood' is left out for launch 73348: "
              + "a value is missing at the end"), log.getMessages());
    }
  }

  @Test
  void passesOptionsOfTelegram() {
    finishLaunch(rule("quiet", "@channel", "ok", Map.of("telegramOptions",
        Map.of("disable_notification", true, "message_thread_id", 12, "text", "is not replaced"))));

    assertEquals(Map.of("chat_id", "@channel", "text", "ok", "parse_mode", "HTML", "disable_notification", true,
        "message_thread_id", 12), sent.get(0));
    assertEquals("https://proxy.example/bot1:key/sendMessage", address);
  }

  @Test
  void failedRuleDoesNotStopTheOthers() {
    comparison = () -> Optional.of(new LaunchComparison(launch(), List.of(new FailedTest("no path", null)), 0));
    finishLaunch(rule("broken markup", "1", "REJECT <b>"), rule("not built", "2", "FAIL {newFailures.list}"),
        rule("good", "3", "ok"));

    assertEquals(List.of("ok"), sent.stream().map(body -> body.get("text")).toList());
  }

  @Test
  void showsWhatChangedSincePreviousLaunch() {
    List<FailedTest> failed = IntStream.rangeClosed(1, 12)
        .mapToObj(number -> new FailedTest("test_" + number + "<1>.js", "10.20." + number)).toList();
    Launch previous = new Launch(73103L);
    previous.setNumber(33L);
    comparison = () -> Optional.of(new LaunchComparison(previous, failed, 6));

    finishLaunch(rule("changes", "1", "new {newFailures}, fixed {fixed}\n{newFailures.list}\n"
        + "<a href=\"{previous.link}\">#{previous.number}</a>", Map.of("comparedBy", List.of("suite"))));
    assertEquals(List.of("suite"), comparedBy);

    List<String> lines = text(0).lines().toList();
    assertEquals("new 12, fixed 6", lines.get(0));
    assertEquals("\u2022 <a href=\"" + LINK + "/10/20/1/log\">test_1&lt;1&gt;.js</a>", lines.get(1));
    assertEquals("\u2026 +2", lines.get(11));
    assertEquals("<a href=\"https://rp.example/ui/#demo/launches/all/73103\">#33</a>", lines.get(12));
  }

  @Test
  void hidesChangesWithoutPreviousLaunchOrWhenComparisonFails() {
    String template = "failed {statistics$executions$failed}\n\nsince #{previous.number?}: new {newFailures}";
    comparison = Optional::empty;
    finishLaunch(rule("first launch", "1", template));
    comparison = () -> {
      throw new IllegalStateException("no database");
    };
    finishLaunch(rule("no database", "2", template));

    assertEquals(List.of("failed 346", "failed 346"), sent.stream().map(body -> body.get("text")).toList());
  }
}
