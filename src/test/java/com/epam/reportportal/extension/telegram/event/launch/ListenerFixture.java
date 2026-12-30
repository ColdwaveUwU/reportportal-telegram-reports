package com.epam.reportportal.extension.telegram.event.launch;

import static com.epam.reportportal.extension.telegram.TestRepositories.repository;
import static com.epam.reportportal.extension.telegram.TestSecrets.SECRETS;
import static org.junit.jupiter.api.Assertions.assertEquals;

import ch.qos.logback.classic.Level;
import com.epam.reportportal.extension.event.LaunchFinishedPluginEvent;
import com.epam.reportportal.extension.telegram.ManualExecutor;
import com.epam.reportportal.extension.telegram.TestLaunches;
import com.epam.reportportal.extension.telegram.TestLog;
import com.epam.reportportal.extension.telegram.TestMessages;
import com.epam.reportportal.extension.telegram.TestRules;
import com.epam.reportportal.extension.telegram.TestTelegram;
import com.epam.reportportal.extension.telegram.TestTelegram.Answer;
import com.epam.reportportal.extension.telegram.TestTransactions;
import com.epam.reportportal.extension.telegram.analysis.AnalysisWaiter;
import com.epam.reportportal.extension.telegram.analysis.StoppedLaunches;
import com.epam.reportportal.extension.telegram.analysis.Waiting;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison;
import com.epam.reportportal.extension.telegram.launch.EntityFinder;
import com.epam.reportportal.extension.telegram.message.MessageBuilder;
import com.epam.reportportal.extension.telegram.rule.ProjectSwitches;
import com.epam.reportportal.extension.telegram.rule.RuleDetails;
import com.epam.reportportal.extension.telegram.rule.SendCases;
import com.epam.reportportal.extension.telegram.sender.MessageQueue;
import com.epam.reportportal.extension.telegram.sender.MessageRenewal;
import com.epam.reportportal.extension.telegram.sender.RuleAddresses;
import com.epam.reportportal.extension.telegram.sender.TelegramApi;
import com.epam.reportportal.extension.telegram.sender.TelegramSender;
import com.epam.ta.reportportal.dao.LaunchRepository;
import com.epam.ta.reportportal.dao.ProjectRepository;
import com.epam.ta.reportportal.entity.ItemAttribute;
import com.epam.ta.reportportal.entity.launch.Launch;
import com.epam.ta.reportportal.entity.project.Project;
import com.epam.ta.reportportal.entity.project.email.SenderCase;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * A launch, its rules, the listener that reports it, and Telegram that accepts messages.
 */
abstract class ListenerFixture {

  static final String LINK = "https://rp.example/ui/#demo/launches/all/73348";

  final List<Map<String, Object>> sent = new ArrayList<>();
  final Map<Waiting, Runnable> afterAnalysis = new HashMap<>();
  final List<SenderCase> rules = new ArrayList<>();
  /** The names of the rules in the order of creation. The same name means the same rule. */
  final List<String> names = new ArrayList<>();
  final Project project = new Project(1L, "demo") {
    @Override
    public Set<SenderCase> getSenderCases() {
      return new LinkedHashSet<>(rules);
    }
  };
  final ManualExecutor executor = new ManualExecutor();
  final Launch launch = launch();
  Supplier<Optional<String>> logins = Optional::empty;
  boolean autoAnalysis;
  String telegramSwitch = "true";
  boolean isTelegramBusy;
  boolean isLaunchDeleted;
  boolean isProjectDeleted;
  final TestTransactions transactions = new TestTransactions();
  String address;
  List<String> comparedBy;
  Supplier<Optional<LaunchComparison>> comparison = () -> {
    throw new AssertionError("a template without the comparison should not ask for it");
  };

  void endAnalysis() {
    afterAnalysis.values().forEach(Runnable::run);
    executor.run();
  }

  /**
   * @param lines all the expected log lines about messages that are not sent, in any order
   */
  static void assertNamed(List<String> lines, Runnable action) {
    try (TestLog listener = new TestLog(LaunchTasks.class, AutomaticReports.class, MessageRenewal.class);
        TestLog queue = new TestLog(MessageQueue.class)) {
      action.run();
      assertEquals(lines.stream().sorted().toList(), listener.getMessages(Level.INFO).stream().sorted().toList());
      assertEquals(List.of(), queue.getMessages());
    }
  }

  String text(int index) {
    return (String) sent.get(index).get("text");
  }

  void finishLaunch(SenderCase... launchRules) {
    rules.clear();
    rules.addAll(List.of(launchRules));
    Map<String, String> switches = new HashMap<>(Map.of("notifications.enabled", "true",
        "analyzer.isAutoAnalyzerEnabled", String.valueOf(autoAnalysis)));
    if (telegramSwitch != null) {
      switches.put(ProjectSwitches.TELEGRAM, telegramSwitch);
    }
    TestRules.setSwitches(project, switches);
    create().onApplicationEvent(new LaunchFinishedPluginEvent(73348L, 1L, LINK));
    executor.run();
  }

  /**
   * Has no table, so the listener reports every event.
   */
  static ReportJournal noJournal() {
    return new ReportJournal(new DriverManagerDataSource()) {
      @Override
      Optional<Claim> claim(Long launchId) {
        return Optional.of(new Claim(launchId, null, Set.of()));
      }
    };
  }

  TelegramLaunchFinishEventListener create() {
    MessageBuilder builder = new MessageBuilder(TestMessages.TEMPLATES, (launchId, keys) -> {
      comparedBy = keys;
      return comparison.get();
    }, id -> logins.get());
    RuleAddresses addresses = new RuleAddresses(SECRETS);
    TelegramSender sender = new TelegramSender(new TelegramApi(new TestTelegram(this::answer), "https://proxy.example/"),
        TestMessages.nothingToRemember());
    ProjectRepository projects = repository(ProjectRepository.class, id -> isProjectDeleted ? null : project);
    LaunchRepository launches = repository(LaunchRepository.class, id -> isLaunchDeleted ? null : launch);
    EntityFinder entities = new EntityFinder(projects, launches);
    return new TelegramLaunchFinishEventListener(
        new AutomaticReports(entities, new SendCases(null), builder, addresses, transactions), waiter(),
        new MessageQueue(new MessageRenewal(entities, addresses, transactions)::renew, sender::send, executor,
            executor::getTime), new LaunchTasks(executor, executor::getTime, new StoppedLaunches()), noJournal());
  }

  Answer answer(URI requested, Map<String, Object> message) {
    assertEquals(0, transactions.countOpen(), "the database is held while Telegram answers");
    if (isTelegramBusy) {
      return new Answer(502, "");
    }
    if (String.valueOf(message.get("text")).startsWith("REJECT")) {
      return new Answer(400, "{\"description\":\"can't parse entities\"}");
    }
    sent.add(message);
    address = requested.toString();
    return new Answer(200, "{\"ok\":true}");
  }

  /**
   * Collects the actions that wait for the analysis. The test runs them itself.
   */
  AnalysisWaiter waiter() {
    return new AnalysisWaiter(null, executor, Duration.ZERO, executor::getTime, new StoppedLaunches()) {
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

  SenderCase rule(String name, String chatId, String template) {
    return rule(name, chatId, template, Map.of());
  }

  SenderCase rule(String name, String chatId, String template, Map<String, Object> settings) {
    Map<String, Object> options = new HashMap<>(settings);
    options.putIfAbsent("automatic", true);
    options.putAll(Map.of("chatId", SECRETS.encrypt(1L, RuleDetails.CHAT, chatId), "apiKey",
        SECRETS.encrypt(1L, RuleDetails.TOKEN, "key")));
    options.put("messageTemplate", template);
    if (!names.contains(name)) {
      names.add(name);
    }
    return TestRules.rule(names.indexOf(name), name, options);
  }

  static Launch launch() {
    Launch launch = TestLaunches.launch(73348);
    launch.setUserId(1L);
    launch.setName("Desktop <Tests>");
    launch.setDescription("A & \"B\"");
    launch.setAttributes(Set.of(new ItemAttribute("branch", "v10.0.5.55", false)));
    launch.setStatistics(TestLaunches.statistics(Map.of("executions$total", 15184, "executions$passed", 14838,
        "executions$failed", 346, "defects$product_bug$total", 342, "defects$product_bug$pb_known", 251)));
    return launch;
  }
}
