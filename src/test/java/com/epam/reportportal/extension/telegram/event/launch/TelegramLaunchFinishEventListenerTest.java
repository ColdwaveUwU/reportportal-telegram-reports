package com.epam.reportportal.extension.telegram.event.launch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.event.LaunchFinishedPluginEvent;
import com.epam.reportportal.extension.telegram.analysis.AnalysisWaiter;
import com.epam.reportportal.extension.telegram.binary.MessageTemplateStore;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison.FailedTest;
import com.epam.reportportal.extension.telegram.event.launch.resolver.AttachmentResolver;
import com.epam.reportportal.extension.telegram.event.launch.resolver.SenderCaseMatcher;
import com.epam.reportportal.extension.telegram.factory.PropertyCollectorFactory;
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
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

class TelegramLaunchFinishEventListenerTest {

  private static final String LINK = "https://rp.example/ui/#docsserver/launches/all/73348";

  private final List<Map<String, Object>> sent = new ArrayList<>();
  private final List<Runnable> afterAnalysis = new ArrayList<>();
  private boolean autoAnalysis;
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
    assertTrue(text.contains("FAILED: 346\n"), text);
    assertFalse(text.contains("${"), text);
    assertEquals(text, text(1));
  }

  @Test
  void waitsForAnalysisWhenProjectHasIt() {
    autoAnalysis = true;
    finishLaunch(rule("analyzed", "1", "ok"));
    assertEquals(0, sent.size());

    afterAnalysis.forEach(Runnable::run);
    assertEquals("ok", text(0));
  }

  @Test
  void doesNotWaitWithoutRules() {
    autoAnalysis = true;
    finishLaunch();
    assertEquals(0, afterAnalysis.size());
  }

  @Test
  void sendsEveryRuleItsOwnMessage() {
    finishLaunch(
        rule("short", "1", "${STATUS_ICON} ${PROJECT_NAME}: ${FAILED}/${TOTAL}, ${PASS_RATE}, ${LAUNCH_DURATION}"),
        rule("bugs", "2", "${attribute:branch} known ${statistics$defects$product_bug$pb_known}"
            + "${#SKIPPED}, skipped ${SKIPPED}${/SKIPPED}${#PRODUCT_BUG}, bugs ${PRODUCT_BUG}${/PRODUCT_BUG}"));

    assertEquals("\u274C docsserver: 346/15184, 97.7%, 1h 27m", text(0));
    assertEquals("v10.0.5.55 known 251, bugs 342", text(1));
    assertEquals(List.of(1L, 2L), sent.stream().map(body -> body.get("chat_id")).toList());
  }

  @Test
  void rejectedRuleDoesNotStopTheOthers() {
    finishLaunch(rule("broken markup", "1", "REJECT <b>"), rule("wrong chat", "chat", "x"), rule("good", "3", "ok"));

    assertEquals(List.of("ok"), sent.stream().map(body -> body.get("text")).toList());
  }

  @Test
  void showsWhatChangedSincePreviousLaunch() {
    List<FailedTest> failed = IntStream.rangeClosed(1, 12)
        .mapToObj(number -> new FailedTest("test_" + number + "<1>.js", "10.20." + number)).toList();
    comparison = () -> Optional.of(new LaunchComparison(73103, 33, failed, 6));

    finishLaunch(rule("changes", "1", "new ${NEW_FAILED}, fixed ${FIXED}\n${NEW_FAILED_LIST}\n"
        + "<a href=\"${PREVIOUS_LAUNCH_LINK}\">#${PREVIOUS_LAUNCH_NUMBER}</a>"));

    List<String> lines = text(0).lines().toList();
    assertEquals("new 12, fixed 6", lines.get(0));
    assertEquals("\u2022 <a href=\"" + LINK + "/10/20/1/log\">test_1&lt;1&gt;.js</a>", lines.get(1));
    assertEquals("\u2026 +2", lines.get(11));
    assertEquals("<a href=\"https://rp.example/ui/#docsserver/launches/all/73103\">#33</a>", lines.get(12));
  }

  @Test
  void hidesChangesWithoutPreviousLaunchOrWhenComparisonFails() {
    String template = "failed ${FAILED}${#PREVIOUS_LAUNCH_NUMBER}, new ${NEW_FAILED}${/PREVIOUS_LAUNCH_NUMBER}";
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

  private void finishLaunch(SenderCase... rules) {
    Project project = new Project(1L, "docsserver");
    project.setSenderCases(new LinkedHashSet<>(List.of(rules)));
    Set<ProjectAttribute> attributes = new HashSet<>(Set.of(enabled("notifications.enabled", project),
        enabled(TelegramLaunchFinishEventListener.TELEGRAM_NOTIFICATION_ATTRIBUTE, project)));
    if (autoAnalysis) {
      attributes.add(enabled("analyzer.isAutoAnalyzerEnabled", project));
    }
    project.setProjectAttributes(attributes);
    AnalysisWaiter waiter = new AnalysisWaiter(new PGSimpleDataSource(), null, null, null, null) {
      @Override
      public void runAfterAnalysis(Long launchId, Runnable action) {
        afterAnalysis.add(action);
      }
    };

    RestTemplate telegram = new RestTemplate() {
      @Override
      @SuppressWarnings("unchecked")
      public <T> ResponseEntity<T> postForEntity(String url, Object request, Class<T> type, Object... variables) {
        Map<String, Object> body = ((HttpEntity<Map<String, Object>>) request).getBody();
        if (String.valueOf(body.get("text")).startsWith("REJECT")) {
          throw HttpClientErrorException.create(HttpStatus.BAD_REQUEST, "Bad Request", null,
              "{\"description\":\"can't parse entities\"}".getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);
        }
        sent.add(body);
        return ResponseEntity.ok(null);
      }
    };
    SenderCaseMatcher everyRule = new SenderCaseMatcher(null) {
      @Override
      public boolean isSenderCaseMatched(SenderCase senderCase, Launch launch) {
        return true;
      }
    };
    new TelegramLaunchFinishEventListener(repository(ProjectRepository.class, project),
        repository(LaunchRepository.class, launch()), everyRule,
        new TelegramSender(new AttachmentResolver(new MessageTemplateStore("src/main/resources"),
            new PropertyCollectorFactory(), launchId -> comparison.get()), telegram), waiter,
        TransactionOperations.withoutTransaction())
        .onApplicationEvent(new LaunchFinishedPluginEvent(73348L, 1L, LINK));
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

  private static SenderCase rule(String name, String chatId, String template) {
    Map<String, Object> options = new HashMap<>(Map.of("chatId", chatId, "apiKey", "key"));
    options.put("messageTemplate", template);
    SenderCase rule = new SenderCase();
    rule.setId((long) name.hashCode());
    rule.setRuleName(name);
    rule.setType("telegram");
    rule.setEnabled(true);
    rule.setRuleDetails(new SenderCaseOptions(options));
    return rule;
  }

  private static Launch launch() {
    Launch launch = new Launch(73348L);
    launch.setName("Desktop <Tests>");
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
