package com.epam.reportportal.extension.telegram;

import static com.epam.reportportal.extension.telegram.TestRepositories.repository;
import static com.epam.reportportal.extension.telegram.TestWaiting.isOpened;
import static com.epam.reportportal.extension.telegram.TestWaiting.waitFor;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ch.qos.logback.classic.Level;
import com.epam.reportportal.extension.event.LaunchFinishedPluginEvent;
import com.epam.reportportal.extension.telegram.analysis.AnalysisWaiter;
import com.epam.reportportal.extension.telegram.analysis.StoppedLaunches;
import com.epam.reportportal.extension.telegram.rule.SecretsWatch;
import com.epam.reportportal.extension.telegram.sender.MessageQueue;
import com.epam.ta.reportportal.dao.LaunchRepository;
import com.epam.ta.reportportal.dao.ProjectRepository;
import com.epam.ta.reportportal.entity.launch.Launch;
import com.epam.ta.reportportal.entity.project.Project;
import com.epam.ta.reportportal.entity.project.email.SenderCase;
import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

/**
 * Checks which parts of the plugin block each other, and what happens to unfinished work when the plugin stops. The name of
 * every launch is its id.
 */
class PluginThreadsTest extends PluginFixture {

  /** The number of messages that may be on their way to Telegram at the same time. */
  private static final int SENDING = 8;
  private static final int READING_THREADS = 4;
  private static final String READING = "telegram-plugin-reading";

  private final Set<SenderCase> rules = ConcurrentHashMap.newKeySet();
  private final Map<String, String> switches = new HashMap<>(Map.of("notifications.enabled", "true",
      "analyzer.isAutoAnalyzerEnabled", "false"));
  private final CountDownLatch end = new CountDownLatch(1);
  private TelegramServer telegram;

  @BeforeEach
  void startTelegram() throws IOException {
    telegram = new TelegramServer();
    telegram.answer(request -> request.body().contains("slow") ? TelegramServer.NONE : TelegramServer.ACCEPTED);
    properties.put("telegram.api.url", telegram.getUrl());
    beans.put("projectRepository", repository(ProjectRepository.class, id -> createProject()));
    beans.put("launchRepository", repository(LaunchRepository.class, PluginThreadsTest::createLaunch));
  }

  @AfterEach
  void stopTelegram() throws IOException {
    end.countDown();
    telegram.close();
  }

  private Project createProject() {
    Project project = new Project(1L, "demo");
    project.setSenderCases(new LinkedHashSet<>(rules));
    TestRules.setSwitches(project, switches);
    return project;
  }

  private static Launch createLaunch(long id) {
    Launch launch = TestLaunches.launch(id);
    launch.setName(String.valueOf(id));
    return launch;
  }

  /**
   * @param launch the only launch the rule is for
   */
  private void addRule(long launch, String chat) {
    addRule(launch, chat, Map.of());
  }

  private void addRule(long launch, String chat, Map<String, Object> more) {
    Map<String, Object> details = new HashMap<>(more);
    details.putAll(Map.of("chatId", chat, "apiKey", "1:key", "automatic", true, "messageTemplate", "to " + chat));
    SenderCase rule = TestRules.rule(rules.size() + 1L, chat, details);
    rule.setLaunchNames(Set.of(String.valueOf(launch)));
    rules.add(rule);
  }

  private static void finish(Plugin plugin, long launch) {
    plugin.context().publishEvent(new LaunchFinishedPluginEvent(launch, 1L, ""));
  }

  private boolean hasCome(String chat) throws InterruptedException {
    return waitFor(() -> telegram.getRequests().stream().anyMatch(request -> request.body().contains("to " + chat)));
  }

  @Test
  void slowChatsDoNotHoldUpOthers() throws InterruptedException {
    IntStream.range(1, SENDING).forEach(number -> addRule(1, "@slow" + number));
    addRule(2, "@quick");
    addRule(3, "@next");
    try (Plugin plugin = start()) {
      finish(plugin, 1);
      assertTrue(waitFor(() -> telegram.getRequests().size() == SENDING - 1), "all the slow ones at once");
      finish(plugin, 2);
      finish(plugin, 3);
      assertTrue(hasCome("@quick"));
      assertTrue(hasCome("@next"));
    }
  }

  /**
   * The plugin still reads finished launches and encrypts tokens while Telegram does not answer.
   */
  @Test
  void databaseIsReadWhileTelegramTakesNothing() throws InterruptedException {
    IntStream.rangeClosed(1, SENDING + 5).forEach(number -> addRule(1, "@slow" + number));
    addRule(2, "@quick");
    database.update("INSERT INTO sender_case VALUES (1, 1, 'telegram', '{}')");
    try (Plugin plugin = start(); TestLog log = new TestLog(MessageQueue.class, StoppedLaunches.class)) {
      finish(plugin, 1);
      assertTrue(waitFor(() -> telegram.getRequests().size() == SENDING));
      assertEquals(SENDING, countThreads("telegram-plugin-sending"));
      int before = transactions.get();
      finish(plugin, 2);
      assertTrue(waitFor(() -> transactions.get() == before + 2), "the launch is read twice: its rules, then its messages");

      plugin.extension().destroy();
      assertEquals(6, log.getMessages(Level.ERROR).stream().filter(line -> line.endsWith("the plugin is stopped")).count(),
          "five messages in the queue and the message of launch 2, wherever it is by now: " + log.getMessages());
    }
  }

  /**
   * Different threads work with the database and with Telegram, so a hanging database does not block the messages that are
   * already built.
   */
  @Test
  void messagesGoWhileDatabaseHangs() throws InterruptedException {
    addRule(1, "@slow");
    addRule(2, "@slow");
    CountDownLatch hanging = new CountDownLatch(READING_THREADS);
    TestLog log = new TestLog(StoppedLaunches.class);
    List<Integer> namedBeforeInterrupt = new CopyOnWriteArrayList<>();
    beans.put("launchRepository", repository(LaunchRepository.class, id -> {
      if (id > 2) {
        hanging.countDown();
        if (!isOpened(end)) {
          namedBeforeInterrupt.add(log.getMessages().size());
        }
      }
      return createLaunch(id);
    }));
    CountDownLatch isAnswered = new CountDownLatch(1);
    telegram.answer(request -> {
      isOpened(isAnswered);
      return TelegramServer.ACCEPTED;
    });
    try (log; Plugin plugin = start()) {
      finish(plugin, 1);
      finish(plugin, 2);
      assertTrue(waitFor(() -> telegram.getRequests().size() == 1), "the second one is in the queue of its chat");
      IntStream.rangeClosed(3, 7).forEach(launch -> finish(plugin, launch));
      assertTrue(isOpened(hanging));
      assertEquals(READING_THREADS, countThreads(READING));
      isAnswered.countDown();
      assertTrue(waitFor(() -> telegram.getRequests().size() == 2));

      plugin.extension().destroy();
      assertEquals(IntStream.rangeClosed(3, 7)
          .mapToObj(launch -> "The messages of launch " + launch + " are not sent yet: the plugin is stopped").toList(),
          log.getMessages().stream().sorted().toList());
      assertTrue(waitFor(() -> findThreads().isEmpty()));
      assertEquals(Collections.nCopies(READING_THREADS, 5), namedBeforeInterrupt,
          "all the launches are named before the threads stop");
    }
  }

  /**
   * One rule is building its message, and another one waits for the analysis. Two parts of the plugin hold the launch then.
   */
  @Test
  void namesLaunchOnceWhenTwoPartsHoldIt() throws InterruptedException {
    switches.put("analyzer.isAutoAnalyzerEnabled", "true");
    addRule(1, "@at-once", Map.of("analysisQuietMinutes", 0));
    addRule(1, "@later", Map.of());
    AtomicInteger readings = new AtomicInteger();
    CountDownLatch building = new CountDownLatch(1);
    beans.put("launchRepository", repository(LaunchRepository.class, id -> {
      if (readings.incrementAndGet() == 2) {
        building.countDown();
        isOpened(end);
      }
      return createLaunch(id);
    }));
    try (Plugin plugin = start(); TestLog log = new TestLog(StoppedLaunches.class);
        TestLog waiting = new TestLog(AnalysisWaiter.class)) {
      finish(plugin, 1);
      assertTrue(isOpened(building));
      assertTrue(waitFor(() -> waiting.getMessages().size() == 1));
      plugin.extension().destroy();
      assertEquals(List.of("The messages of launch 1 are not sent yet: the plugin is stopped"), log.getMessages());
    }
  }

  @Test
  void takesAddressOfTelegramWithSpacesAround() throws InterruptedException {
    properties.put("telegram.api.url", " " + telegram.getUrl() + "\n");
    addRule(1, "@quick");
    try (Plugin plugin = start()) {
      finish(plugin, 1);
      assertTrue(hasCome("@quick"));
    }
  }

  @Test
  void namesLaunchThatWaitsForAnalysisWhenItIsStopped() throws InterruptedException {
    switches.put("analyzer.isAutoAnalyzerEnabled", "true");
    addRule(1, "@quick");
    try (Plugin plugin = start(); TestLog log = new TestLog(StoppedLaunches.class);
        TestLog waiting = new TestLog(AnalysisWaiter.class)) {
      finish(plugin, 1);
      assertTrue(waitFor(() -> waiting.getMessages().size() == 1), "there are no marks to look at here, and it says so");
      plugin.extension().destroy();
      plugin.extension().destroy();
      assertEquals(List.of("The messages of launch 1 are not sent yet: the plugin is stopped"), log.getMessages());
      assertEquals(List.of(), telegram.getRequests());
    }
  }

  @Test
  void hasNoThreadsAfterItIsStopped() throws InterruptedException {
    addRule(1, "@quick");
    try (Plugin plugin = start()) {
      finish(plugin, 1);
      assertTrue(hasCome("@quick"));
      assertEquals(Set.of(READING, "telegram-plugin-sending"), findThreads());
      plugin.extension().destroy();
      assertTrue(waitFor(() -> findThreads().isEmpty()));
    }
  }

  @Test
  void hasNoThreadsWhenItFailsToStart() throws InterruptedException {
    assertTrue(waitFor(() -> findThreads().isEmpty()), "those of the test before");
    TelegramPluginExtension extension = createExtension();
    extension.destroy();
    database.execute("DROP TABLE project_attribute");
    try (AnnotationConfigApplicationContext context = createContext()) {
      context.getAutowireCapableBeanFactory().autowireBean(extension);
      assertThrows(RuntimeException.class, extension::start);
      assertNull(extension.getCommonCommand("sendReport"));
      extension.destroy();
      assertEquals(Set.of(), findThreads());
    }
  }

  /**
   * The plugin stops while it encrypts tokens, and then the connection to the database breaks.
   */
  @Test
  void saysNothingOfTokensAfterItIsStopped() throws SQLException, InterruptedException {
    try (Connection user = source.getConnection(); Statement lock = user.createStatement();
        TestLog log = new TestLog(SecretsWatch.class)) {
      user.setAutoCommit(false);
      lock.execute("LOCK TABLE sender_case");
      Plugin plugin = start();
      String waiting = "SELECT pid FROM pg_stat_activity WHERE wait_event_type = 'Lock' AND query LIKE '%sender_case%'";
      assertTrue(waitFor(() -> !database.queryForList(waiting).isEmpty()));
      assertEquals(Set.of(READING), findThreads());
      plugin.close();
      database.queryForList("SELECT pg_terminate_backend(pid) FROM (" + waiting + ") waiting");
      assertTrue(waitFor(() -> findThreads().isEmpty()));
      assertEquals(List.of(), log.getMessages());
    }
  }
}
