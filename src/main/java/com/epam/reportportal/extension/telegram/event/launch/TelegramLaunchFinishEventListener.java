/*
 * Copyright 2024 EPAM Systems
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
/*
 * Modified: part of reportportal-telegram-reports, based on plugin-telegram 1.1.0 by EPAM Systems.
 */
package com.epam.reportportal.extension.telegram.event.launch;

import com.epam.reportportal.extension.event.LaunchFinishedPluginEvent;
import com.epam.reportportal.extension.telegram.analysis.AnalysisWaiter;
import com.epam.reportportal.extension.telegram.analysis.AnalysisWaiter.Waiting;
import com.epam.reportportal.extension.telegram.rule.RuleSettings;
import com.epam.reportportal.extension.telegram.rule.SenderCaseMatcher;
import com.epam.reportportal.extension.telegram.sender.MessageQueue;
import com.epam.reportportal.extension.telegram.sender.TelegramMessage;
import com.epam.reportportal.extension.telegram.sender.TelegramSender;
import com.epam.reportportal.rules.exception.ErrorType;
import com.epam.reportportal.rules.exception.ReportPortalException;
import com.epam.ta.reportportal.dao.LaunchRepository;
import com.epam.ta.reportportal.dao.ProjectRepository;
import com.epam.ta.reportportal.entity.enums.ProjectAttributeEnum;
import com.epam.ta.reportportal.entity.enums.StatusEnum;
import com.epam.ta.reportportal.entity.launch.Launch;
import com.epam.ta.reportportal.entity.project.Project;
import com.epam.ta.reportportal.entity.project.ProjectUtils;
import com.epam.ta.reportportal.entity.project.email.SenderCase;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.stream.Collectors;
import org.apache.commons.lang3.BooleanUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationListener;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Sends the messages of the rules a finished launch fits, after its auto-analysis when the project has one: every rule
 * says how long to wait for it. All of it is done in the threads of the plugin: those of ReportPortal are few and serve
 * its other events too.
 *
 * @author <a href="mailto:andrei_piankouski@epam.com">Andrei Piankouski</a>
 */
public class TelegramLaunchFinishEventListener implements
    ApplicationListener<LaunchFinishedPluginEvent> {

  private static final Logger LOGGER = LoggerFactory.getLogger(TelegramLaunchFinishEventListener.class);

  public final static String TELEGRAM_NOTIFICATION_ATTRIBUTE = "notifications.telegram.enabled";

  private static final Waiting NO_WAITING = new Waiting(Duration.ZERO, Duration.ZERO);

  private final ProjectRepository projectRepository;

  private final LaunchRepository launchRepository;

  private final SenderCaseMatcher senderCaseMatcher;

  private final TelegramSender sender;

  private final MessageQueue messageQueue;

  private final AnalysisWaiter analysisWaiter;

  private final TransactionOperations transaction;

  private final Executor executor;

  /**
   * The launches no thread has been free for yet.
   */
  private final Set<LaunchFinishedPluginEvent> queued = ConcurrentHashMap.newKeySet();

  /**
   * What is known of a finished launch before the wait.
   *
   * @param endTime    tells this finish from a later one: a rerun that is finished has a wait of its own, on another
   *                   server of ReportPortal too
   * @param isAnalyzed whether the project has the auto-analysis on
   * @param waitings   by the ids of the rules
   */
  private record Finish(Instant endTime, boolean isAnalyzed, Map<Long, Waiting> waitings) {

    private Waiting getWaiting(SenderCase rule) {
      return waitings.getOrDefault(rule.getId(), findWaiting(rule, isAnalyzed));
    }
  }

  /**
   * @param transaction a short one, only for reading: nothing is sent to Telegram in it
   */
  public TelegramLaunchFinishEventListener(ProjectRepository projectRepository, LaunchRepository launchRepository,
      SenderCaseMatcher senderCaseMatcher, TelegramSender sender, MessageQueue messageQueue,
      AnalysisWaiter analysisWaiter, TransactionOperations transaction, Executor executor) {
    this.projectRepository = projectRepository;
    this.launchRepository = launchRepository;
    this.senderCaseMatcher = senderCaseMatcher;
    this.sender = sender;
    this.messageQueue = messageQueue;
    this.analysisWaiter = analysisWaiter;
    this.transaction = transaction;
    this.executor = executor;
  }

  @Override
  public void onApplicationEvent(LaunchFinishedPluginEvent event) {
    queued.add(event);
    try {
      executor.execute(() -> {
        queued.remove(event);
        process(event, () -> waitForAnalysis(event));
      });
    } catch (RejectedExecutionException e) {
      close();
    }
  }

  /**
   * Names in the log the launches that no thread will be free for.
   */
  public void close() {
    queued.removeIf(event -> {
      LOGGER.error("The messages of launch {} are not sent: the plugin is stopped", event.getSource());
      return true;
    });
  }

  private static void process(LaunchFinishedPluginEvent event, Runnable action) {
    try {
      action.run();
    } catch (RuntimeException | Error e) {
      LOGGER.error("Failed to process Telegram notification for launch {}", event.getSource(), e);
    }
  }

  /**
   * A rule is sent once, after the wait it has now, even when it is changed meanwhile; one that appears meanwhile is sent
   * after the wait that is the same as its own.
   */
  private void waitForAnalysis(LaunchFinishedPluginEvent event) {
    Finish finish = transaction.execute(status -> read(event));
    Map<Waiting, Runnable> sendings = new HashMap<>();
    for (Waiting waiting : Set.copyOf(finish.waitings().values())) {
      sendings.put(waiting, () -> process(event, () -> send(event, finish, waiting)));
    }
    analysisWaiter.runAfterAnalysis(event.getSource(), sendings);
  }

  /**
   * Only the rules for such launches are waited for: the marks of a launch nobody is told of are not looked at.
   */
  private Finish read(LaunchFinishedPluginEvent event) {
    Project project = getProject(event.getProjectId());
    Launch launch = getLaunch(event.getSource());
    boolean isAnalyzed = isEnabled(project, ProjectAttributeEnum.AUTO_ANALYZER_ENABLED.getAttribute(), false);
    return new Finish(launch.getEndTime(), isAnalyzed, getRules(project).stream()
        .filter(rule -> senderCaseMatcher.isLaunchMatched(rule, launch))
        .collect(Collectors.toMap(SenderCase::getId, rule -> findWaiting(rule, isAnalyzed))));
  }

  /**
   * The launch and its statistics are read anew after the wait.
   */
  private void send(LaunchFinishedPluginEvent event, Finish finish, Waiting waiting) {
    List<TelegramMessage> messages = transaction.execute(status -> build(event, finish, waiting));
    messages.forEach(messageQueue::add);
  }

  /**
   * A launch that is run again has half of its results now, and a message comes after its new end.
   */
  private List<TelegramMessage> build(LaunchFinishedPluginEvent event, Finish finish, Waiting waiting) {
    Project project = getProject(event.getProjectId());
    Launch launch = getLaunch(event.getSource());
    if (launch.getStatus() == StatusEnum.IN_PROGRESS || !Objects.equals(launch.getEndTime(), finish.endTime())) {
      LOGGER.info("The messages of launch {} are left for the end of its rerun", launch.getId());
      return List.of();
    }
    return getRules(project).stream().filter(rule -> waiting.equals(finish.getWaiting(rule)))
        .filter(rule -> senderCaseMatcher.isSenderCaseMatched(rule, launch))
        .flatMap(rule -> sender.buildWhenDue(project, rule, launch, event.getLaunchLink()).stream()).toList();
  }

  /**
   * The rule is read again for a message that is about to be sent, since it may have waited for Telegram.
   *
   * @return the message with the chat, the token and the options the rule has now, empty when it does not send by itself any
   *     more or is for other launches now; that is not known of a launch that has been deleted meanwhile
   */
  public Optional<TelegramMessage> renew(TelegramMessage message) {
    return transaction.execute(status -> projectRepository.findById(message.projectId()).flatMap(project -> {
      Optional<Launch> launch = launchRepository.findById(message.launchId());
      return getRules(project).stream().filter(rule -> rule.getId().equals(message.ruleId()))
          .filter(rule -> launch.map(found -> senderCaseMatcher.isLaunchMatched(rule, found)).orElse(true)).findFirst()
          .map(rule -> sender.address(project, rule, message.launchId(), RuleSettings.of(rule), message.text()));
    }));
  }

  private static Waiting findWaiting(SenderCase rule, boolean isAnalyzed) {
    return isAnalyzed ? RuleSettings.of(rule).waiting() : NO_WAITING;
  }

  private Project getProject(Long projectId) {
    return projectRepository.findById(projectId)
        .orElseThrow(() -> new ReportPortalException(ErrorType.PROJECT_NOT_FOUND, projectId));
  }

  private Launch getLaunch(Long launchId) {
    return launchRepository.findById(launchId)
        .orElseThrow(() -> new ReportPortalException(ErrorType.LAUNCH_NOT_FOUND, launchId));
  }

  /**
   * The rules that send by themselves now, in the order they were created: none when the messages are switched off in the
   * project. A project created since the plugin was loaded has no switch of Telegram yet: that is on, as it is after the
   * next load.
   */
  private List<SenderCase> getRules(Project project) {
    if (!isEnabled(project, ProjectAttributeEnum.NOTIFICATIONS_ENABLED.getAttribute(), false)
        || !isEnabled(project, TELEGRAM_NOTIFICATION_ATTRIBUTE, true)) {
      return List.of();
    }
    return project.getSenderCases().stream().filter(SenderCase::isEnabled)
        .filter(rule -> TelegramSender.RULE_TYPE.equals(rule.getType()))
        .filter(rule -> RuleSettings.of(rule).isAutomatic()).sorted(Comparator.comparing(SenderCase::getId)).toList();
  }

  private static boolean isEnabled(Project project, String attribute, boolean byDefault) {
    String value = ProjectUtils.getConfigParameters(project.getProjectAttributes()).get(attribute);
    return value == null ? byDefault : BooleanUtils.toBoolean(value);
  }
}
