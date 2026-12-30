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
import com.epam.reportportal.extension.telegram.template.HtmlProblems;
import com.epam.reportportal.extension.telegram.utils.DatabaseErrors;
import com.epam.reportportal.extension.telegram.utils.LogText;
import com.epam.ta.reportportal.entity.launch.Launch;
import com.epam.ta.reportportal.entity.project.Project;
import java.util.List;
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
   * What was known when the launch finished.
   *
   * @param isAnalyzed whether the project has the auto-analysis on
   * @param rules      the ids of the rules that are to report the launch
   * @param reported   the ids of the rules that have reported this end of the launch before
   */
  record ReportPlan(FinishedLaunch launch, boolean isAnalyzed, Set<Long> rules, Set<Long> reported) {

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
          .map(TelegramRule::getId).collect(Collectors.toSet()), Set.copyOf(reported));
    });
  }

  /**
   * Reads the launch, its statistics and the rules again, because they may have changed during the wait.
   *
   * @return the messages of all the rules that report the launch now, also of the ones that did not at its end
   */
  List<TelegramMessage> build(LaunchFinishedPluginEvent event, ReportPlan plan) {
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
          .filter(rule -> !plan.reported().contains(rule.getId()) && rule.fits(launch))
          .flatMap(rule -> build(rule, reported).stream()).toList();
    });
  }

  /**
   * An error in one rule is written to the log and does not stop the other rules. So does a lack of memory or of stack: the
   * settings of the rule may have caused it.
   *
   * @return empty when the launch does not meet the condition of the rule or the message has no text
   * @throws RuntimeException when the database is down for a moment, see {@link DatabaseErrors}
   * @throws Error when no rule can have its message, see {@link #concernsEveryRule}
   */
  Optional<TelegramMessage> build(TelegramRule rule, ReportedLaunch reported) {
    Long launchId = reported.launch().getId();
    try {
      if (!sendCases.isMet(rule, reported.launch())) {
        return Optional.empty();
      }
      LaunchMessage message = messageBuilder.build(reported, rule.getSettings().content());
      if (message.isEmpty()) {
        warnAboutMistakes(rule, launchId, message);
        return Optional.empty();
      }
      return isDue(rule, launchId, message)
          ? Optional.of(addresses.address(rule, FinishedLaunch.of(reported.launch()), message.text())) : Optional.empty();
    } catch (RuntimeException | Error e) {
      if (concernsEveryRule(e)) {
        throw e;
      }
      LOGGER.error("The message of rule '{}' for launch {} is not built", LogText.toLine(rule.getName()), launchId, e);
      return Optional.empty();
    }
  }

  /**
   * The database is down for a moment, or the plugin itself is broken: a class cannot be loaded, usually because the file of
   * the plugin has been replaced, or Java has failed inside. Then the launch stays unreported in the table, and the next
   * start of the plugin takes it.
   */
  private static boolean concernsEveryRule(Throwable error) {
    return DatabaseErrors.mayPass(error) || error instanceof LinkageError || error instanceof InternalError;
  }

  /**
   * A message without a text is no mistake: a rule may have nothing to say about a launch.
   */
  private static void warnAboutMistakes(TelegramRule rule, Long launchId, LaunchMessage message) {
    List<String> mistakes = message.problems().stream().filter(problem -> !problem.equals(HtmlProblems.EMPTY)).toList();
    if (!mistakes.isEmpty()) {
      LOGGER.warn("The message of rule '{}' for launch {} is not sent, it is empty: {}", LogText.toLine(rule.getName()),
          launchId, LogText.toLine(String.join("; ", mistakes)));
    }
  }

  /**
   * A condition with a mistake does not hold the message back. An extra message is noticed, a missing one is not.
   */
  private static boolean isDue(TelegramRule rule, Long launchId, LaunchMessage message) {
    Verdict verdict = message.check(rule.getSettings().autoReport().condition());
    verdict.mistake().ifPresent(mistake -> LOGGER.warn("The condition of rule '{}' is left out for launch {}: {}",
        LogText.toLine(rule.getName()), launchId, LogText.toLine(mistake)));
    return verdict.isMet() || verdict.mistake().isPresent();
  }
}
