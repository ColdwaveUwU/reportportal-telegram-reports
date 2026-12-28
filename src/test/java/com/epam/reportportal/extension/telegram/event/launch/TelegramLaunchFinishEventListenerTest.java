package com.epam.reportportal.extension.telegram.event.launch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.epam.reportportal.extension.event.LaunchFinishedPluginEvent;
import com.epam.reportportal.extension.telegram.ManualExecutor;
import com.epam.reportportal.extension.telegram.analysis.AnalysisWaiter;
import com.epam.reportportal.extension.telegram.analysis.AnalysisWaiter.Waiting;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison.FailedTest;
import com.epam.reportportal.extension.telegram.rule.SenderCaseMatcher;
import com.epam.reportportal.extension.telegram.sender.MessageBuilder;
import com.epam.reportportal.extension.telegram.sender.MessageQueue;
import com.epam.reportportal.extension.telegram.sender.TelegramSender;
import com.epam.ta.reportportal.dao.LaunchRepository;
import com.epam.ta.reportportal.dao.ProjectRepository;
import com.epam.ta.reportportal.entity.ItemAttribute;
import com.epam.ta.reportportal.entity.attribute.Attribute;
import com.epam.ta.reportportal.entity.enums.StatusEnum;
import com.epam.ta.reportportal.entity.launch.Launch;
import com.epam.ta.reportportal.entity.project.Project;
import com.epam.ta.reportportal.entity.project.ProjectAttribute;
import com.epam.ta.reportportal.entity.project.email.SenderCase;
import com.epam.ta.reportportal.entity.project.email.SenderCaseOptions;
import com.epam.ta.reportportal.entity.statistics.Statistics;
import com.epam.ta.reportportal.entity.statistics.StatisticsField;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

class TelegramLaunchFinishEventListenerTest {

  private static final String LINK = "https://rp.example/ui/#demo/launches/all/73348";

  private final List<Map<String, Object>> sent = new ArrayList<>();
  private final Map<Waiting, Runnable> afterAnalysis = new HashMap<>();
  private final List<SenderCase> rules = new ArrayList<>();
  /** The rules in the order they were created; the same name is the same rule. */
  private final List<String> names = new ArrayList<>();
  private final Set<ProjectAttribute> switches = new HashSet<>();
  private final ManualExecutor executor = new ManualExecutor();
  private final Launch launch = launch();
  private boolean autoAnalysis;
  private String telegramSwitch = "true";
  private int openTransactions;
  private String address;
  private List<String> comparedBy;
  private Supplier<Optional<LaunchComparison>> comparison = () -> {
    throw new AssertionError("a template without the comparison should not ask for it");
  };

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

  @Test
  void waitsForAnalysisWhenProjectHasIt() {
    autoAnalysis = true;
    finishLaunch(rule("usual", "1", "usual"), rule("usual too", "2", "usual"),
        rule("impatient", "3", "impatient", Map.of("analysisQuietMinutes", 0)));
    assertEquals(0, sent.size());

    afterAnalysis.get(new Waiting(Duration.ZERO, Duration.ofMinutes(30))).run();
    executor.run();
    assertEquals(List.of("impatient"), sent.stream().map(body -> body.get("text")).toList());
    rules.clear();
    rules.addAll(List.of(rule("usual too", "2", "changed", Map.of("analysisQuietMinutes", 5)),
        rule("impatient", "3", "not sent again"), rule("new", "4", "new")));
    afterAnalysis.get(new Waiting(Duration.ofMinutes(3), Duration.ofMinutes(30))).run();
    executor.run();
    assertEquals(List.of("impatient", "changed", "new"), sent.stream().map(body -> body.get("text")).toList());

    switches.removeIf(attribute -> "notifications.enabled".equals(attribute.getAttribute().getName()));
    afterAnalysis.values().forEach(Runnable::run);
    executor.run();
    assertEquals(3, sent.size());
  }

  @Test
  void leavesLaunchThatIsRunAgain() {
    autoAnalysis = true;
    finishLaunch(rule("usual", "1", "{status}"));
    launch.setStatus(StatusEnum.IN_PROGRESS);
    afterAnalysis.values().forEach(Runnable::run);
    executor.run();
    assertEquals(0, sent.size());

    launch.setStatus(StatusEnum.PASSED);
    launch.setEndTime(launch.getEndTime().plusSeconds(60));
    afterAnalysis.values().forEach(Runnable::run);
    executor.run();
    assertEquals(0, sent.size(), "the new end is waited for by the server that was told of it");

    finishLaunch(rule("usual", "1", "{status}"));
    afterAnalysis.values().forEach(Runnable::run);
    executor.run();
    assertEquals(List.of("PASSED"), sent.stream().map(body -> body.get("text")).toList());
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
    new TelegramLaunchFinishEventListener(null, null, null, null, null, waiter(), transaction, executor)
        .onApplicationEvent(new LaunchFinishedPluginEvent(73348L, 1L, LINK));
    assertEquals(0, asked.get());
    executor.run();
    assertEquals(1, asked.get());

  }

  @Test
  void namesLaunchesThatNoThreadWasFreeFor() {
    ListAppender<ILoggingEvent> log = new ListAppender<>();
    Logger logger = (Logger) LoggerFactory.getLogger(TelegramLaunchFinishEventListener.class);
    logger.addAppender(log);
    log.start();
    try {
      AtomicBoolean isStopped = new AtomicBoolean();
      TelegramLaunchFinishEventListener listener = new TelegramLaunchFinishEventListener(null, null, null, null, null, null,
          null, action -> {
            if (isStopped.get()) {
              throw new RejectedExecutionException();
            }
          });
      LongStream.of(1, 2).forEach(id -> listener.onApplicationEvent(new LaunchFinishedPluginEvent(id, 1L, LINK)));
      assertEquals(List.of(), log.list);

      listener.close();
      isStopped.set(true);
      listener.onApplicationEvent(new LaunchFinishedPluginEvent(3L, 1L, LINK));
      assertEquals(LongStream.of(1, 2, 3)
          .mapToObj(id -> "The messages of launch " + id + " are not sent: the plugin is stopped").toList(),
          log.list.stream().map(ILoggingEvent::getFormattedMessage).sorted().toList());
    } finally {
      logger.detachAppender(log);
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
        rule("short", "1", "{status.icon} {project}: {statistics$executions$failed}/{statistics$executions$total}, {passingRate}, {duration}"),
        rule("bugs", "2", "{attributes.branch} known {statistics$defects$product_bug$pb_known}"
            + "[, skipped {statistics$executions$skipped?}][, bugs {statistics$defects$product_bug$total?}]\nto investigate {statistics$defects$to_investigate$total?}"));

    assertEquals("\u274C demo: 346/15184, 97.7%, 1h 27m", text(0));
    assertEquals("v10.0.5.55 known 251, bugs 342", text(1));
    assertEquals(List.of("1", "2"), sent.stream().map(body -> body.get("chat_id")).toList());
  }

  @Test
  void sendsOnlyWhenConditionIsMet() {
    finishLaunch(rule("met", "1", "met", Map.of("condition", "{passingRate} < 98 and {attributes.branch} = v10*")),
        rule("not met", "2", "not met", Map.of("condition", "{passingRate} < 95")),
        rule("not understood", "3", "not understood", Map.of("condition", "{passed} <")),
        rule("nothing to say", "4", "{#statistics$executions$skipped}Skipped{/statistics$executions$skipped}"));

    assertEquals(List.of("met", "not understood"), sent.stream().map(body -> body.get("text")).toList());
  }

  @Test
  void passesOptionsOfTelegram() {
    finishLaunch(rule("quiet", "@channel", "ok", Map.of("telegramOptions",
        Map.of("disable_notification", true, "message_thread_id", 12, "text", "is not replaced"))));

    assertEquals(Map.of("chat_id", "@channel", "text", "ok", "parse_mode", "HTML", "disable_notification", true,
        "message_thread_id", 12), sent.get(0));
    assertEquals("https://proxy.example/botkey/sendMessage", address);
  }

  @Test
  void failedRuleDoesNotStopTheOthers() {
    comparison = () -> Optional.of(new LaunchComparison(launch(), List.of(new FailedTest("no path", null)), 0));
    finishLaunch(rule("broken markup", "1", "REJECT <b>"), rule("not built", "2", "FAIL {fixed}"), rule("good", "3", "ok"));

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

  private String text(int index) {
    return (String) sent.get(index).get("text");
  }

  private void finishLaunch(SenderCase... launchRules) {
    rules.clear();
    rules.addAll(List.of(launchRules));
    Project project = new Project(1L, "demo") {
      @Override
      public Set<SenderCase> getSenderCases() {
        return new LinkedHashSet<>(rules);
      }
    };
    switches.clear();
    switches.add(enabled("notifications.enabled", project));
    if (telegramSwitch != null) {
      switches.add(enabled(TelegramLaunchFinishEventListener.TELEGRAM_NOTIFICATION_ATTRIBUTE, project)
          .withValue(telegramSwitch));
    }
    if (autoAnalysis) {
      switches.add(enabled("analyzer.isAutoAnalyzerEnabled", project));
    }
    project.setProjectAttributes(switches);
    RestTemplate telegram = new RestTemplate() {
      @Override
      @SuppressWarnings("unchecked")
      public <T> ResponseEntity<T> postForEntity(String url, Object request, Class<T> type, Object... variables) {
        assertEquals(0, openTransactions, "the database is held while Telegram answers");
        Map<String, Object> body = ((HttpEntity<Map<String, Object>>) request).getBody();
        if (String.valueOf(body.get("text")).startsWith("REJECT")) {
          throw HttpClientErrorException.create(HttpStatus.BAD_REQUEST, "Bad Request", null,
              "{\"description\":\"can't parse entities\"}".getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);
        }
        sent.add(body);
        address = url;
        return (ResponseEntity<T>) ResponseEntity.ok("{\"ok\":true}");
      }
    };
    SenderCaseMatcher everyRule = new SenderCaseMatcher(null) {
      @Override
      public boolean isSenderCaseMatched(SenderCase senderCase, Launch launch) {
        return true;
      }
    };
    TelegramSender sender = new TelegramSender(
        new MessageBuilder(Path.of("src/main/resources/message-template/template.txt"), (launchId, keys) -> {
          comparedBy = keys;
          return comparison.get();
        }, id -> Optional.empty()), telegram, "https://proxy.example/");
    TransactionOperations transaction = new TransactionOperations() {
      @Override
      public <T> T execute(TransactionCallback<T> action) {
        openTransactions++;
        try {
          return action.doInTransaction(new SimpleTransactionStatus());
        } finally {
          openTransactions--;
        }
      }
    };
    new TelegramLaunchFinishEventListener(repository(ProjectRepository.class, project),
        repository(LaunchRepository.class, launch), everyRule, sender,
        new MessageQueue(sender::send, executor, executor::getTime), waiter(), transaction, executor)
        .onApplicationEvent(new LaunchFinishedPluginEvent(73348L, 1L, LINK));
    executor.run();
  }

  /**
   * What waits for the analysis is run by the test.
   */
  private AnalysisWaiter waiter() {
    return new AnalysisWaiter(new PGSimpleDataSource(), executor, Duration.ZERO, executor::getTime) {
      @Override
      public void runAfterAnalysis(Long launchId, Map<Waiting, Runnable> actions) {
        afterAnalysis.clear();
        actions.forEach((waiting, action) -> {
          if (waiting.limit().isZero()) {
            action.run();
          } else {
            afterAnalysis.put(waiting, action);
          }
        });
      }
    };
  }

  @SuppressWarnings("unchecked")
  private static <T> T repository(Class<T> type, Object found) {
    return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
        (proxy, method, arguments) -> "findById".equals(method.getName()) ? Optional.of(found) : null);
  }

  private static ProjectAttribute enabled(String name, Project project) {
    Attribute attribute = new Attribute();
    attribute.setName(name);
    return new ProjectAttribute().withAttribute(attribute).withProject(project).withValue("true");
  }

  private SenderCase rule(String name, String chatId, String template) {
    return rule(name, chatId, template, Map.of());
  }

  private SenderCase rule(String name, String chatId, String template, Map<String, Object> settings) {
    Map<String, Object> options = new HashMap<>(settings);
    options.putAll(Map.of("chatId", chatId, "apiKey", "key"));
    options.put("messageTemplate", template);
    SenderCase rule = new SenderCase();
    if (!names.contains(name)) {
      names.add(name);
    }
    rule.setId((long) names.indexOf(name));
    rule.setRuleName(name);
    rule.setType("telegram");
    rule.setEnabled(true);
    rule.setRuleDetails(new SenderCaseOptions(options));
    return rule;
  }

  private static Launch launch() {
    Launch launch = new Launch(73348L);
    launch.setName("Desktop <Tests>");
    launch.setDescription("A & \"B\"");
    launch.setNumber(35L);
    launch.setStatus(StatusEnum.FAILED);
    launch.setStartTime(Instant.parse("2026-12-24T19:50:57Z"));
    launch.setEndTime(Instant.parse("2026-12-24T21:18:03Z"));
    launch.setAttributes(Set.of(new ItemAttribute("branch", "v10.0.5.55", false)));
    Set<Statistics> statistics = new LinkedHashSet<>();
    Map.of("statistics$executions$total", 15184, "statistics$executions$passed", 14838, "statistics$executions$failed", 346,
        "statistics$defects$product_bug$total", 342, "statistics$defects$product_bug$pb_known", 251)
        .forEach((field, count) -> statistics.add(new Statistics(new StatisticsField(field), count)));
    launch.setStatistics(statistics);
    return launch;
  }
}
