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
import com.epam.reportportal.extension.telegram.event.launch.resolver.SenderCaseMatcher;
import com.epam.reportportal.extension.telegram.rule.RuleSettings;
import com.epam.reportportal.extension.telegram.sender.TelegramSender;
import com.epam.reportportal.rules.exception.ErrorType;
import com.epam.reportportal.rules.exception.ReportPortalException;
import com.epam.ta.reportportal.dao.LaunchRepository;
import com.epam.ta.reportportal.dao.ProjectRepository;
import com.epam.ta.reportportal.entity.enums.ProjectAttributeEnum;
import com.epam.ta.reportportal.entity.launch.Launch;
import com.epam.ta.reportportal.entity.project.Project;
import com.epam.ta.reportportal.entity.project.ProjectUtils;
import com.epam.ta.reportportal.entity.project.email.SenderCase;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.apache.commons.lang3.BooleanUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationListener;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Sends the messages of the rules a finished launch fits, after its auto-analysis when the project has one: every rule
 * says how long to wait for it.
 *
 * @author <a href="mailto:andrei_piankouski@epam.com">Andrei Piankouski</a>
 */
public class TelegramLaunchFinishEventListener implements
    ApplicationListener<LaunchFinishedPluginEvent> {

  private static final Logger LOGGER = LoggerFactory.getLogger(TelegramLaunchFinishEventListener.class);

  public final static String TELEGRAM_NOTIFICATION_ATTRIBUTE = "notifications.telegram.enabled";

  private final ProjectRepository projectRepository;

  private final LaunchRepository launchRepository;

  private final SenderCaseMatcher senderCaseMatcher;

  private final TelegramSender sender;

  private final AnalysisWaiter analysisWaiter;

  private final TransactionOperations transaction;

  public TelegramLaunchFinishEventListener(ProjectRepository projectRepository, LaunchRepository launchRepository,
      SenderCaseMatcher senderCaseMatcher, TelegramSender sender, AnalysisWaiter analysisWaiter,
      TransactionOperations transaction) {
    this.projectRepository = projectRepository;
    this.launchRepository = launchRepository;
    this.senderCaseMatcher = senderCaseMatcher;
    this.sender = sender;
    this.analysisWaiter = analysisWaiter;
    this.transaction = transaction;
  }

  @Override
  public void onApplicationEvent(LaunchFinishedPluginEvent event) {
    try {
      Project project = getProject(event.getProjectId());
      List<SenderCase> rules = getRules(project);
      if (rules.isEmpty()) {
        return;
      }
      if (isEnabled(project, ProjectAttributeEnum.AUTO_ANALYZER_ENABLED.getAttribute())) {
        waitForAnalysis(event, rules);
      } else {
        send(event, rule -> true);
      }
    } catch (Exception e) {
      LOGGER.error("Failed to process Telegram notification for launch {}", event.getSource(), e);
    }
  }

  /**
   * A rule is sent once, after the wait it has now, even when it is changed meanwhile; one that appears meanwhile is sent
   * after the wait that is the same as its own.
   */
  private void waitForAnalysis(LaunchFinishedPluginEvent event, List<SenderCase> rules) {
    Map<Long, Waiting> waitings = rules.stream().collect(
        Collectors.toMap(SenderCase::getId, TelegramLaunchFinishEventListener::getWaiting));
    Set.copyOf(waitings.values()).forEach(waiting -> analysisWaiter.runAfterAnalysis(event.getSource(), waiting,
        () -> sendInTransaction(event,
            rule -> waiting.equals(waitings.getOrDefault(rule.getId(), getWaiting(rule))))));
  }

  /**
   * The wait ends in a thread of the plugin, where the launch and its statistics are read anew.
   */
  private void sendInTransaction(LaunchFinishedPluginEvent event, Predicate<SenderCase> chosen) {
    try {
      transaction.executeWithoutResult(status -> send(event, chosen));
    } catch (Exception e) {
      LOGGER.error("Failed to process Telegram notification for launch {}", event.getSource(), e);
    }
  }

  private void send(LaunchFinishedPluginEvent event, Predicate<SenderCase> chosen) {
    Project project = getProject(event.getProjectId());
    Launch launch = launchRepository.findById(event.getSource())
        .orElseThrow(() -> new ReportPortalException(ErrorType.LAUNCH_NOT_FOUND, event.getSource()));
    getRules(project).stream().filter(chosen).filter(rule -> senderCaseMatcher.isSenderCaseMatched(rule, launch))
        .forEach(rule -> sender.sendWhenDue(project, rule, launch, event.getLaunchLink()));
  }

  private static Waiting getWaiting(SenderCase rule) {
    return RuleSettings.of(rule).waiting();
  }

  private Project getProject(Long projectId) {
    return projectRepository.findById(projectId)
        .orElseThrow(() -> new ReportPortalException(ErrorType.PROJECT_NOT_FOUND, projectId));
  }

  /**
   * The rules that send now: none when the messages are switched off in the project.
   */
  private List<SenderCase> getRules(Project project) {
    if (!isEnabled(project, ProjectAttributeEnum.NOTIFICATIONS_ENABLED.getAttribute())
        || !isEnabled(project, TELEGRAM_NOTIFICATION_ATTRIBUTE)) {
      return List.of();
    }
    return project.getSenderCases().stream().filter(SenderCase::isEnabled)
        .filter(rule -> TelegramSender.RULE_TYPE.equals(rule.getType())).toList();
  }

  private boolean isEnabled(Project project, String attribute) {
    Map<String, String> projectConfig = ProjectUtils.getConfigParameters(project.getProjectAttributes());
    return BooleanUtils.toBoolean(projectConfig.get(attribute));
  }
}
