package com.epam.reportportal.extension.telegram;

import static com.epam.reportportal.extension.telegram.TestRepositories.repository;
import static com.epam.reportportal.extension.telegram.TestWaiting.isOpened;
import static com.epam.reportportal.extension.telegram.TestWaiting.waitFor;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.event.LaunchFinishedPluginEvent;
import com.epam.reportportal.extension.telegram.TelegramServer.Answer;
import com.epam.reportportal.extension.telegram.analysis.AnalysisWaiter;
import com.epam.ta.reportportal.dao.LaunchRepository;
import com.epam.ta.reportportal.dao.ProjectRepository;
import com.epam.ta.reportportal.entity.project.Project;
import com.epam.ta.reportportal.entity.project.email.SenderCase;
import java.io.IOException;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Checks that every finished launch is reported once, whatever happens to the events of ReportPortal and to the plugin. The
 * table of launches is a real one. The first start of the plugin was an hour ago.
 */
class MissedLaunchesTest extends PluginFixture {

  private static final String ADDRESS = "https://rp.example/ui/";

  private final Set<SenderCase> rules = new LinkedHashSet<>();
  private final Map<String, String> switches = new HashMap<>(Map.of("notifications.enabled", "true",
      "analyzer.isAutoAnalyzerEnabled", "false"));
  private TelegramServer telegram;

  @BeforeEach
  void prepare() throws IOException, InterruptedException {
    telegram = new TelegramServer();
    properties.put("telegram.api.url", telegram.getUrl());
    beans.put("projectRepository", repository(ProjectRepository.class, id -> createProject()));
    beans.put("launchRepository", repository(LaunchRepository.class, TestLaunches::launch));
    database.execute("DROP TABLE IF EXISTS telegram_report, launch; ALTER TABLE project ADD name VARCHAR DEFAULT 'demo'; "
        + "CREATE TABLE launch (id BIGINT PRIMARY KEY, project_id BIGINT, status VARCHAR, mode VARCHAR, "
        + "start_time TIMESTAMP, end_time TIMESTAMP)");
    try (Plugin first = start()) {
      assertTrue(waitForRows("SELECT to_regclass('telegram_report') IS NOT NULL"));
    }
    database.update("UPDATE telegram_report SET end_time = end_time - INTERVAL '1 hour'");
  }

  @AfterEach
  void stopTelegram() throws IOException {
    telegram.close();
    database.execute("DROP TABLE launch, telegram_report");
  }

  private Project createProject() {
    Project project = new Project(1L, "demo");
    project.setSenderCases(new LinkedHashSet<>(rules));
    TestRules.setSwitches(project, switches);
    return project;
  }

  private void addRule(String text) {
    rules.add(TestRules.rule(rules.size() + 1L, text, Map.of("chatId", "@" + text, "apiKey", "1:key", "automatic", true,
        "messageTemplate", text + " {id} {link}")));
  }

  private static void finish(long launch) {
    database.update("INSERT INTO launch VALUES (?, 1, 'FAILED', 'DEFAULT', now() AT TIME ZONE 'UTC' - INTERVAL '1 hour', "
        + "now() AT TIME ZONE 'UTC' - INTERVAL '3 minutes')", launch);
  }

  private static void tell(Plugin plugin, long launch) {
    plugin.context().publishEvent(new LaunchFinishedPluginEvent(launch, 1L, link(launch)));
  }

  private static String link(long launch) {
    return ADDRESS + "#demo/launches/all/" + launch;
  }

  private static boolean waitForRows(String condition) throws InterruptedException {
    return waitFor(() -> Boolean.TRUE.equals(database.queryForObject(condition, Boolean.class)));
  }

  private static boolean waitUntilDone(int launches) throws InterruptedException {
    return waitForRows("SELECT count(*) = " + launches + " FROM telegram_report WHERE launch_id > 0 AND is_done");
  }

  private List<String> getTexts() {
    return telegram.getRequests().stream().map(request -> {
      try {
        return request.read().path("text").asText();
      } catch (IOException e) {
        throw new AssertionError(e);
      }
    }).sorted().toList();
  }

  @Test
  void reportsLaunchesWithoutEventsAndWithTheirLinks() throws InterruptedException {
    addRule("a");
    finish(5);
    try (Plugin plugin = start()) {
      assertTrue(waitUntilDone(1));
      tell(plugin, 5);
      finish(6);
      tell(plugin, 6);
      assertTrue(waitUntilDone(2));
      plugin.context().publishEvent(new LaunchFinishedPluginEvent(9L, 2L, "https://evil.example/#other/launches/all/9"));
      assertTrue(waitForRows("SELECT count(*) = 1 FROM telegram_report WHERE owner = 'https://evil.example/'"));
    }
    finish(7);
    try (Plugin next = start()) {
      assertTrue(waitUntilDone(3));
    }
    assertEquals(List.of("a 5", "a 6 " + link(6), "a 7 " + link(7)), getTexts(),
        "the first one has no link: no event has told the address yet; an address of another project is not used");
  }

  /**
   * The table of tests is absent here, so the analysis cannot be seen, and the log says so when the wait has begun.
   */
  private void waitForAnalysis(TestLog log, int waits) throws InterruptedException {
    assertTrue(waitFor(() -> log.getMessages().size() == waits), log.getMessages().toString());
  }

  @Test
  void nextStartReportsWhatWaitedForAnalysis() throws InterruptedException {
    switches.put("analyzer.isAutoAnalyzerEnabled", "true");
    addRule("a");
    finish(5);
    try (TestLog log = new TestLog(AnalysisWaiter.class); Plugin plugin = start()) {
      waitForAnalysis(log, 1);
    }
    assertEquals(List.of(), getTexts());
    switches.put("analyzer.isAutoAnalyzerEnabled", "false");
    try (Plugin next = start()) {
      assertTrue(waitUntilDone(1));
    }
    assertEquals(List.of("a 5"), getTexts());
  }

  @Test
  void nextStartReportsOnlyByRulesThatHaveNotSent() throws InterruptedException {
    addRule("quick");
    addRule("slow");
    finish(5);
    finish(6);
    telegram.answer(request -> request.body().contains("@slow") ? Answer.of(502, "") : TelegramServer.ACCEPTED);
    try (Plugin plugin = start()) {
      assertTrue(waitForRows("SELECT count(*) = 2 FROM telegram_report WHERE reported_rules = '1' AND NOT is_done"));
      assertTrue(waitFor(() -> telegram.getRequests().size() == 3), "the other slow one waits for the first");
    }
    telegram.getRequests().clear();
    telegram.answer(TelegramServer.ACCEPTED);
    try (Plugin next = start()) {
      assertTrue(waitUntilDone(2));
    }
    assertEquals(List.of("slow 5", "slow 6"), getTexts());
  }

  /**
   * The launch is being read when the plugin stops, and the reading ends after that.
   */
  @Test
  void nextStartReportsWhatWasBeingBuilt() throws InterruptedException {
    addRule("a");
    finish(5);
    AtomicInteger readings = new AtomicInteger();
    CountDownLatch building = new CountDownLatch(1);
    CountDownLatch isStopped = new CountDownLatch(1);
    beans.put("launchRepository", repository(LaunchRepository.class, id -> {
      if (readings.incrementAndGet() == 2) {
        building.countDown();
        while (isStopped.getCount() > 0) {
          Thread.onSpinWait();
        }
      }
      return TestLaunches.launch(id);
    }));
    try (Plugin plugin = start()) {
      assertTrue(isOpened(building));
    }
    isStopped.countDown();
    assertTrue(waitFor(() -> findThreads().isEmpty()));
    assertEquals(List.of(), getTexts());
    try (Plugin next = start()) {
      assertTrue(waitUntilDone(1));
    }
    assertEquals(List.of("a 5"), getTexts());
  }

  /**
   * The late event means that the analysis has only begun.
   */
  @Test
  void beginsWaitAgainWhenEventComesLate() throws InterruptedException {
    switches.put("analyzer.isAutoAnalyzerEnabled", "true");
    addRule("a");
    finish(5);
    try (TestLog log = new TestLog(AnalysisWaiter.class); Plugin plugin = start()) {
      waitForAnalysis(log, 1);
      tell(plugin, 5);
      waitForAnalysis(log, 2);
      switches.put("analyzer.isAutoAnalyzerEnabled", "false");
      tell(plugin, 5);
      assertTrue(waitUntilDone(1), "the rules are planned again, and now nothing is waited for");
      tell(plugin, 5);
    }
    assertEquals(List.of("a 5 " + link(5)), getTexts());
  }

  @Test
  void doesNotSendWhatAnotherServerHasTaken() throws InterruptedException {
    addRule("a");
    finish(5);
    AtomicInteger readings = new AtomicInteger();
    beans.put("launchRepository", repository(LaunchRepository.class, id -> {
      if (readings.incrementAndGet() == 1) {
        database.update("UPDATE telegram_report SET owner = 'another' WHERE launch_id = 5");
      }
      return TestLaunches.launch(id);
    }));
    try (Plugin plugin = start(); TestLog log = new TestLog("com.epam.reportportal.extension.telegram.event.launch")) {
      assertTrue(waitFor(() -> log.getMessages().stream().anyMatch(line -> line.contains("left to another plugin"))));
    }
    assertEquals(List.of(), getTexts());
  }

  /**
   * The message is on its way to Telegram when the event comes. After that the plugin is stopped, and it waits for the
   * answer.
   */
  @Test
  void sendsOnceWhatIsOnItsWay() throws InterruptedException {
    addRule("a");
    finish(5);
    CountDownLatch isStopping = new CountDownLatch(1);
    telegram.answer(request -> {
      isOpened(isStopping);
      return TelegramServer.ACCEPTED;
    });
    try (Plugin plugin = start()) {
      assertTrue(waitFor(() -> telegram.getRequests().size() == 1));
      tell(plugin, 5);
      assertTrue(waitFor(() -> transactions.get() >= 3), "the rules are planned again");
      CompletableFuture.delayedExecutor(300, TimeUnit.MILLISECONDS).execute(isStopping::countDown);
    }
    try (Plugin next = start()) {
      assertTrue(waitUntilDone(1));
    }
    assertEquals(List.of("a 5"), getTexts());
  }

  @Test
  void closesLaunchThatHasNothingToSend() throws InterruptedException {
    finish(5);
    try (Plugin plugin = start()) {
      assertTrue(waitUntilDone(1), "no rules");
    }
    rules.add(TestRules.rule(1L, "a", Map.of("chatId", "@a", "apiKey", "1:key", "automatic", true, "condition", "1 > 2")));
    finish(6);
    try (Plugin next = start()) {
      assertTrue(waitUntilDone(2), "the condition is not met");
    }
    assertEquals(List.of(), getTexts());
  }

  /**
   * The launch is run again, and its new end has an event of its own.
   */
  @Test
  void doesNotPlanLaunchThatIsRunningAgain() throws InterruptedException {
    switches.put("analyzer.isAutoAnalyzerEnabled", "true");
    addRule("a");
    finish(5);
    try (TestLog log = new TestLog(AnalysisWaiter.class); Plugin plugin = start()) {
      waitForAnalysis(log, 1);
      database.update("UPDATE launch SET status = 'IN_PROGRESS', end_time = NULL");
      switches.put("analyzer.isAutoAnalyzerEnabled", "false");
      tell(plugin, 5);
      finish(6);
      tell(plugin, 6);
      assertTrue(waitForRows("SELECT count(*) = 1 FROM telegram_report WHERE launch_id = 6 AND is_done"));
    }
    assertEquals(List.of("a 6 " + link(6)), getTexts());
  }
}
