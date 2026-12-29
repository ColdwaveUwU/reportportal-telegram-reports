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
import com.epam.reportportal.extension.telegram.sender.MessageQueue;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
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

  private final AutomaticReports reports;
  private final AnalysisWaiter analysisWaiter;
  private final MessageQueue messageQueue;
  private final LaunchTasks tasks;

  public TelegramLaunchFinishEventListener(AutomaticReports reports, AnalysisWaiter analysisWaiter,
      MessageQueue messageQueue, LaunchTasks tasks) {
    this.reports = reports;
    this.analysisWaiter = analysisWaiter;
    this.messageQueue = messageQueue;
    this.tasks = tasks;
  }

  @Override
  public void onApplicationEvent(LaunchFinishedPluginEvent event) {
    tasks.restart(event.getSource(), () -> reports.plan(event), plan -> waitForAnalysis(event, plan));
  }

  /**
   * Every rule waits as long as its settings said when the launch finished, even when a user changes them during the wait. A
   * rule created during the wait is sent together with the rules that have the same wait. When there are none, it is not
   * sent.
   */
  private void waitForAnalysis(LaunchFinishedPluginEvent event, ReportPlan plan) {
    Map<Waiting, Runnable> sendings = new HashMap<>();
    for (Waiting waiting : Set.copyOf(plan.waitings().values())) {
      sendings.put(waiting, () -> tasks.add(event.getSource(), () -> reports.build(event, plan, waiting),
          messages -> messages.forEach(messageQueue::add)));
    }
    analysisWaiter.runAfterAnalysis(event.getSource(), sendings);
  }

  /**
   * Gives up the launches that are not reported yet and names them in the log.
   */
  public void close() {
    tasks.close();
  }
}
