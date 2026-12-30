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
import com.epam.reportportal.extension.telegram.analysis.Waiting;
import com.epam.reportportal.extension.telegram.event.launch.AutomaticReports.ReportPlan;
import com.epam.reportportal.extension.telegram.event.launch.ReportJournal.MissedLaunch;
import com.epam.reportportal.extension.telegram.sender.MessageQueue;
import com.epam.reportportal.extension.telegram.sender.MessageQueue.Report;
import com.epam.reportportal.extension.telegram.sender.TelegramMessage;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationListener;

/**
 * Sends the automatic reports about a finished launch. When the project has the auto-analysis on, every rule waits for it as
 * long as its settings say.
 *
 * <p>The work runs in the threads of the plugin. ReportPortal has few threads for events, and other events need them too.
 *
 * @author <a href="mailto:andrei_piankouski@epam.com">Andrei Piankouski</a>
 */
public class TelegramLaunchFinishEventListener implements
    ApplicationListener<LaunchFinishedPluginEvent> {

  private static final Logger LOGGER = LoggerFactory.getLogger(TelegramLaunchFinishEventListener.class);

  private final AutomaticReports reports;
  private final AnalysisWaiter analysisWaiter;
  private final MessageQueue messageQueue;
  private final LaunchTasks tasks;
  private final ReportJournal journal;
  /**
   * The launches that are reported without an event.
   */
  private final Map<Long, Claim> missed = new ConcurrentHashMap<>();

  public TelegramLaunchFinishEventListener(AutomaticReports reports, AnalysisWaiter analysisWaiter,
      MessageQueue messageQueue, LaunchTasks tasks, ReportJournal journal) {
    this.reports = reports;
    this.analysisWaiter = analysisWaiter;
    this.messageQueue = messageQueue;
    this.tasks = tasks;
    this.journal = journal;
  }

  @Override
  public void onApplicationEvent(LaunchFinishedPluginEvent event) {
    tasks.add(event.getSource(), () -> {
      Optional<Claim> taken = journal.claim(event.getSource()).or(() -> findMissed(event.getSource()));
      journal.rememberAddress(event.getLaunchLink());
      return taken;
    }, claim -> claim.ifPresent(taken -> plan(event, taken, false)));
  }

  /**
   * ReportPortal starts its analysis just before the event. So when the event comes late, the wait has begun too early and
   * has to begin again.
   */
  private Optional<Claim> findMissed(Long launchId) {
    return Optional.ofNullable(missed.get(launchId)).filter(claim -> !claim.isDone() && journal.isLastEnd(claim));
  }

  /**
   * Reports a launch that ReportPortal has not told about.
   */
  void report(MissedLaunch launch) {
    LaunchFinishedPluginEvent event = new LaunchFinishedPluginEvent(launch.id(), launch.projectId(), launch.link());
    missed.values().removeIf(Claim::isDone);
    tasks.add(launch.id(), () -> journal.claim(launch.id()), claim -> claim.ifPresent(taken -> {
      missed.put(launch.id(), taken);
      plan(event, taken, true);
    }));
  }

  /**
   * @param isMissed whether ReportPortal has not told about the launch
   */
  private void plan(LaunchFinishedPluginEvent event, Claim claim, boolean isMissed) {
    tasks.restart(event.getSource(), () -> {
      ReportPlan plan = reports.plan(event, claim.getQueued());
      claim.expect(plan.waitings().keySet());
      if (plan.waitings().isEmpty()) {
        journal.mark(claim, Set.of());
      } else if (isMissed) {
        LOGGER.info("The plugin reports launch {} without an event: ReportPortal has not told about its end, or the plugin "
            + "was stopped before it could report it", event.getSource());
      }
      return plan;
    }, plan -> waitForAnalysis(event, claim, plan));
  }

  /**
   * Every rule waits as long as its settings said when the launch finished, even when a user changes them during the wait. A
   * rule created during the wait is sent together with the rules that have the same wait. When there are none, it is not
   * sent.
   */
  private void waitForAnalysis(LaunchFinishedPluginEvent event, Claim claim, ReportPlan plan) {
    Map<Waiting, Runnable> sendings = new HashMap<>();
    for (Waiting waiting : Set.copyOf(plan.waitings().values())) {
      sendings.put(waiting, () -> tasks.add(event.getSource(), () -> build(event, claim, plan, waiting),
          messages -> messages.forEach(message -> send(message, claim))));
    }
    analysisWaiter.runAfterAnalysis(event.getSource(), sendings);
  }

  /**
   * The rules that have nothing to send are done at once. The others are done when Telegram has their messages.
   */
  private List<TelegramMessage> build(LaunchFinishedPluginEvent event, Claim claim, ReportPlan plan, Waiting waiting) {
    if (!journal.keep(claim)) {
      LOGGER.info("The messages of launch {} are left to another plugin: this one is stopped, or another server has taken "
          + "the launch while the database was down", event.getSource());
      return List.of();
    }
    List<TelegramMessage> messages = reports.build(event, plan, waiting);
    Set<Long> sending = messages.stream().map(TelegramMessage::ruleId).collect(Collectors.toSet());
    claim.expect(sending);
    Set<Long> silent = new HashSet<>(plan.findRules(waiting));
    silent.removeAll(sending);
    journal.mark(claim, silent);
    return messages;
  }

  /**
   * A late event may begin the wait again just when the first wait ends. Then the message is built twice.
   */
  private void send(TelegramMessage message, Claim claim) {
    if (claim.queue(message.ruleId())) {
      messageQueue.add(message, new Report() {
        @Override
        public boolean isWanted() {
          return journal.keep(claim);
        }

        @Override
        public void settle() {
          journal.mark(claim, Set.of(message.ruleId()));
        }
      });
    }
  }

  /**
   * Gives up the launches that are not reported yet and names them in the log.
   */
  public void close() {
    tasks.close();
  }
}
