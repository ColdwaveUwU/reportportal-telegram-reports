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
import com.epam.reportportal.extension.telegram.analysis.Waiting;
import com.epam.reportportal.extension.telegram.launch.EntityFinder;
import com.epam.reportportal.extension.telegram.launch.FinishedLaunch;
import com.epam.reportportal.extension.telegram.launch.FinishedLaunch.Change;
import com.epam.reportportal.extension.telegram.launch.ReportedLaunch;
import com.epam.reportportal.extension.telegram.message.LaunchMessage;
import com.epam.reportportal.extension.telegram.message.LaunchMessage.Verdict;
import com.epam.reportportal.extension.telegram.message.MessageBuilder;
import com.epam.reportportal.extension.telegram.rule.ProjectRules;
import com.epam.reportportal.extension.telegram.rule.ProjectSwitches;
import com.epam.reportportal.extension.telegram.rule.SendCases;
import com.epam.reportportal.extension.telegram.rule.TelegramRule;
import com.epam.reportportal.extension.telegram.sender.RuleAddresses;
import com.epam.reportportal.extension.telegram.sender.TelegramMessage;
import com.epam.reportportal.extension.telegram.utils.DatabaseErrors;
import com.epam.ta.reportportal.entity.launch.Launch;
import com.epam.ta.reportportal.entity.project.Project;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Finds the rules that report a finished launch by themselves and builds their messages. The class only reads the database.
 *
 * @author <a href="mailto:andrei_piankouski@epam.com">Andrei Piankouski</a>
 */
public class AutomaticReports {

  private static final Logger LOGGER = LoggerFactory.getLogger(AutomaticReports.class);

  private final EntityFinder entities;
  private final SendCases sendCases;
  private final MessageBuilder messageBuilder;
  private final RuleAddresses addresses;
  private final TransactionOperations transaction;

  /**
   * What was known when the launch finished: which rules report it and how long each of them waits.
   *
   * @param isAnalyzed whether the project has the auto-analysis on
   * @param waitings   the waits by the ids of the rules
   * @param reported   the ids of the rules that have reported this end of the launch before
   */
  record ReportPlan(FinishedLaunch launch, boolean isAnalyzed, Map<Long, Waiting> waitings, Set<Long> reported) {

    Set<Long> findRules(Waiting waiting) {
      return waitings.keySet().stream().filter(rule -> waiting.equals(waitings.get(rule))).collect(Collectors.toSet());
    }

    private Waiting getWaiting(TelegramRule rule) {
      return waitings.getOrDefault(rule.getId(), findWaiting(rule, isAnalyzed));
    }
  }

  /**
   * @param transaction a short read-only transaction
   */
  public AutomaticReports(EntityFinder entities, SendCases sendCases, MessageBuilder messageBuilder,
      RuleAddresses addresses, TransactionOperations transaction) {
    this.entities = entities;
    this.sendCases = sendCases;
    this.messageBuilder = messageBuilder;
    this.addresses = addresses;
    this.transaction = transaction;
  }

  /**
   * Takes only the rules that fit the launch. Without them the plugin does not watch the analysis at all.
   */
  ReportPlan plan(LaunchFinishedPluginEvent event, Set<Long> reported) {
    return transaction.execute(status -> {
      Project project = entities.getProject(event.getProjectId());
      Launch launch = entities.getLaunch(event.getSource());
      boolean isAnalyzed = new ProjectSwitches(project).isAutoAnalysisOn();
      return new ReportPlan(FinishedLaunch.of(launch), isAnalyzed, new ProjectRules(project).getAutomatic().stream()
          .filter(rule -> rule.fits(launch) && !reported.contains(rule.getId()))
          .collect(Collectors.toMap(TelegramRule::getId, rule -> findWaiting(rule, isAnalyzed))), Set.copyOf(reported));
    });
  }

  /**
   * Reads the launch, its statistics and the rules again, because they may have changed during the wait.
   *
   * @return the messages of the rules with this wait
   */
  List<TelegramMessage> build(LaunchFinishedPluginEvent event, ReportPlan plan, Waiting waiting) {
    return transaction.execute(status -> {
      /*
       * Always roll back: nothing is written. After an error in one rule a commit would fail and lose the messages of the
       * other rules.
       */
      status.setRollbackOnly();
      Project project = entities.getProject(event.getProjectId());
      Launch launch = entities.getLaunch(event.getSource());
      Optional<Change> change = plan.launch().findChange(launch);
      if (change.isPresent()) {
        LOGGER.info("The messages of launch {} {}", launch.getId(), switch (change.get()) {
          case MOVED_TO_DEBUG_MODE -> "are not sent: it is in the debug mode now";
          case RUN_AGAIN -> "are left for the end of its rerun";
        });
        return List.of();
      }
      ReportedLaunch reported = new ReportedLaunch(project.getName(), launch, event.getLaunchLink());
      return new ProjectRules(project).getAutomatic().stream()
          .filter(rule -> !plan.reported().contains(rule.getId()) && waiting.equals(plan.getWaiting(rule)))
          .filter(rule -> rule.fits(launch) && sendCases.isMet(rule, launch))
          .flatMap(rule -> build(rule, reported).stream()).toList();
    });
  }

  /**
   * An error in one rule is written to the log and does not stop the other rules. An error of the database is thrown: while
   * the database is down, no rule can have its message.
   *
   * @return empty when the launch does not meet the condition of the rule or the message has no text
   * @throws RuntimeException when the database is down for a moment, see {@link DatabaseErrors}
   */
  Optional<TelegramMessage> build(TelegramRule rule, ReportedLaunch reported) {
    Long launchId = reported.launch().getId();
    try {
      LaunchMessage message = messageBuilder.build(reported, rule.getSettings().content());
      return message.isEmpty() || !isDue(rule, launchId, message) ? Optional.empty()
          : Optional.of(addresses.address(rule, FinishedLaunch.of(reported.launch()), message.text()));
    } catch (RuntimeException e) {
      if (DatabaseErrors.mayPass(e)) {
        throw e;
      }
      LOGGER.error("The message of rule '{}' for launch {} is not built", rule.getName(), launchId, e);
      return Optional.empty();
    }
  }

  /**
   * A condition with a mistake does not hold the message back. An extra message is noticed, a missing one is not.
   */
  private static boolean isDue(TelegramRule rule, Long launchId, LaunchMessage message) {
    Verdict verdict = message.check(rule.getSettings().autoReport().condition());
    verdict.mistake().ifPresent(mistake -> LOGGER.warn("The condition of rule '{}' is left out for launch {}: {}",
        rule.getName(), launchId, mistake));
    return verdict.isMet() || verdict.mistake().isPresent();
  }

  private static Waiting findWaiting(TelegramRule rule, boolean isAnalyzed) {
    return isAnalyzed ? rule.getSettings().autoReport().waiting() : Waiting.NONE;
  }
}
