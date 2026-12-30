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
package com.epam.reportportal.extension.telegram;

import com.epam.reportportal.extension.CommonPluginCommand;
import com.epam.reportportal.extension.telegram.analysis.AnalysisMarks;
import com.epam.reportportal.extension.telegram.analysis.AnalysisWaiter;
import com.epam.reportportal.extension.telegram.analysis.StoppedLaunches;
import com.epam.reportportal.extension.telegram.command.HideSecretsCommand;
import com.epam.reportportal.extension.telegram.command.MessageRequests;
import com.epam.reportportal.extension.telegram.command.PreviewMessageCommand;
import com.epam.reportportal.extension.telegram.command.ReadOnlyCommand;
import com.epam.reportportal.extension.telegram.command.Rights;
import com.epam.reportportal.extension.telegram.command.SendReplyCommand;
import com.epam.reportportal.extension.telegram.command.SendReportCommand;
import com.epam.reportportal.extension.telegram.command.ShowChatsCommand;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparator;
import com.epam.reportportal.extension.telegram.event.launch.AutomaticReports;
import com.epam.reportportal.extension.telegram.event.launch.LaunchTasks;
import com.epam.reportportal.extension.telegram.event.launch.LaunchWatch;
import com.epam.reportportal.extension.telegram.event.launch.ReportJournal;
import com.epam.reportportal.extension.telegram.event.launch.TelegramLaunchFinishEventListener;
import com.epam.reportportal.extension.telegram.event.plugin.PluginEventListener;
import com.epam.reportportal.extension.telegram.info.PluginInfo;
import com.epam.reportportal.extension.telegram.launch.EntityFinder;
import com.epam.reportportal.extension.telegram.message.DefaultTemplates;
import com.epam.reportportal.extension.telegram.message.MessageBuilder;
import com.epam.reportportal.extension.telegram.rule.RuleSecrets;
import com.epam.reportportal.extension.telegram.rule.SavedSecrets;
import com.epam.reportportal.extension.telegram.rule.SecretsWatch;
import com.epam.reportportal.extension.telegram.rule.SendCases;
import com.epam.reportportal.extension.telegram.sender.MessageQueue;
import com.epam.reportportal.extension.telegram.sender.MessageRenewal;
import com.epam.reportportal.extension.telegram.sender.RuleAddresses;
import com.epam.reportportal.extension.telegram.sender.SentMessages;
import com.epam.reportportal.extension.telegram.sender.TelegramApi;
import com.epam.reportportal.extension.telegram.sender.TelegramSender;
import com.epam.reportportal.extension.telegram.utils.PartialTransaction;
import com.epam.reportportal.extension.telegram.utils.ReadOnlySession;
import com.epam.reportportal.extension.telegram.utils.ReadOnlyTransaction;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.ApplicationListener;
import org.springframework.context.event.ApplicationEventMulticaster;
import org.springframework.context.support.AbstractApplicationContext;
import org.springframework.core.env.PropertyResolver;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Creates all the parts of the plugin, starts them and stops them.
 *
 * @author Andrei Piankouski
 */
final class PluginParts {

  private static final String TEMPLATES = "message-template";

  /**
   * The folder must not be called {@code scripts}. The original plugin-telegram runs every file in that folder, and
   * ReportPortal keeps the files of the old version when a user uploads another one.
   */
  private static final String SCRIPT = "database/telegram_switch.sql";

  /**
   * A property of service-api. The environment variable TELEGRAM_API_URL sets it too.
   */
  private static final String API_URL_PROPERTY = "telegram.api.url";
  private static final String API_URL = "https://api.telegram.org";
  private static final Duration ANALYSIS_POLL = Duration.ofSeconds(15);
  private static final Duration SECRETS_POLL = Duration.ofMinutes(1);
  private static final Duration LAUNCHES_POLL = Duration.ofSeconds(30);
  private static final Duration STOP_TIMEOUT = Duration.ofSeconds(3);

  /**
   * These threads read the database: finished launches, the auto-analysis and the encryption of rules. Each thread of both
   * pools may hold a connection to the database, 12 in total. ReportPortal has 27 connections by default, so more than half
   * are left for it.
   */
  private static final int READING_THREADS = 4;

  /**
   * These threads send messages. A chat that Telegram is slow with holds one thread: up to 10 seconds to connect, and up to
   * 30 seconds of silence before each part of the answer. Other chats wait only when eight chats are slow at once. A thread
   * needs a connection to the database only before and after the request to Telegram.
   */
  private static final int SENDING_THREADS = 8;

  private final ScheduledExecutorService reading = createThreads("telegram-plugin-reading", READING_THREADS);
  private final ScheduledExecutorService sending = createThreads("telegram-plugin-sending", SENDING_THREADS);
  private final Path script;
  private final DataSource dataSource;
  private final ApplicationEventMulticaster events;
  private final ReadOnlySession session;
  private final TransactionOperations transaction;
  private final EntityFinder entities;
  private final RuleSecrets secrets;
  private final RuleAddresses addresses;
  private final DefaultTemplates templates;
  private final MessageBuilder messageBuilder;
  private final TelegramSender sender;
  private final AnalysisWaiter analysisWaiter;
  private final MessageQueue messageQueue;
  private final TelegramLaunchFinishEventListener launchListener;
  private final List<ApplicationListener<?>> listeners;
  private final SecretsWatch secretsWatch;
  private final ReportJournal journal;
  private final LaunchWatch launchWatch;
  private final Map<String, CommonPluginCommand<?>> commands;

  /**
   * @param resources the folder where ReportPortal has unpacked the resources of the plugin
   */
  PluginParts(Path resources, ReportPortalBeans beans) {
    script = resources.resolve(SCRIPT);
    dataSource = beans.dataSource();
    events = beans.context().getBean(AbstractApplicationContext.APPLICATION_EVENT_MULTICASTER_BEAN_NAME,
        ApplicationEventMulticaster.class);

    session = new ReadOnlySession(beans.entityManagerFactory());
    transaction = new ReadOnlyTransaction(beans.transactionManager(), session);
    entities = new EntityFinder(beans.projects(), beans.launches());
    secrets = new RuleSecrets(beans.encryptor());
    addresses = new RuleAddresses(secrets);
    templates = new DefaultTemplates(resources.resolve(TEMPLATES));
    messageBuilder = new MessageBuilder(templates,
        new LaunchComparator(dataSource, beans.launches()::findById)::compare, beans.users()::findLoginById);
    sender = new TelegramSender(new TelegramApi(findApiUrl(beans.context().getEnvironment())),
        new SentMessages(dataSource, new PartialTransaction(beans.transactionManager(), dataSource)));

    StoppedLaunches stoppedLaunches = new StoppedLaunches();
    analysisWaiter = new AnalysisWaiter(new AnalysisMarks(dataSource), reading, ANALYSIS_POLL, System::nanoTime,
        stoppedLaunches);
    messageQueue = new MessageQueue(new MessageRenewal(entities, addresses, transaction)::renew, sender::send, sending,
        System::nanoTime);
    journal = new ReportJournal(dataSource);
    launchListener = new TelegramLaunchFinishEventListener(
        new AutomaticReports(entities, new SendCases(beans.testItems()), messageBuilder, addresses, transaction),
        analysisWaiter, messageQueue, new LaunchTasks(reading, System::nanoTime, stoppedLaunches), journal);
    launchWatch = new LaunchWatch(journal, launchListener);
    listeners = List.of(new PluginEventListener(beans.integrationTypes(), new PluginInfo(resources)), launchListener);
    secretsWatch = new SecretsWatch(new SavedSecrets(secrets, dataSource));
    commands = createCommands().collect(Collectors.toMap(CommonPluginCommand::getName,
        command -> new ReadOnlyCommand<>(command, session)));
  }

  /**
   * A new command is one more line here. The constructor wraps every command into {@link ReadOnlyCommand}.
   */
  private Stream<CommonPluginCommand<?>> createCommands() {
    Rights rights = Rights.ofCurrentUser();
    MessageRequests requests = new MessageRequests(entities, transaction);
    return Stream.of(
        new PreviewMessageCommand(entities, messageBuilder, templates, rights),
        new SendReportCommand(rights, requests, addresses, messageBuilder, sender),
        new SendReplyCommand(rights, requests, addresses, messageBuilder, sender),
        new HideSecretsCommand(secrets, rights),
        new ShowChatsCommand(secrets, rights));
  }

  /**
   * The threads are daemons, so ReportPortal does not wait for them when it stops. The pool starts a thread only when it
   * gets a task.
   */
  private static ScheduledExecutorService createThreads(String name, int number) {
    ScheduledThreadPoolExecutor threads = new ScheduledThreadPoolExecutor(number, action -> {
      Thread thread = new Thread(action, name);
      thread.setDaemon(true);
      return thread;
    });
    threads.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
    return threads;
  }

  /**
   * The setting often comes from a file, so it may have spaces around the address.
   */
  private static String findApiUrl(PropertyResolver properties) {
    return StringUtils.defaultIfBlank(StringUtils.strip(properties.getProperty(API_URL_PROPERTY)), API_URL);
  }

  Map<String, CommonPluginCommand<?>> getCommands() {
    return commands;
  }

  /**
   * Runs the script first, because it may fail. ReportPortal forgets a plugin that has failed to start and creates another
   * one. Nobody would stop the listeners and the threads of the first plugin.
   */
  void start() {
    runScript();
    listeners.forEach(events::addApplicationListener);
    secretsWatch.start(reading, SECRETS_POLL);
    launchWatch.start(reading, LAUNCHES_POLL);
  }

  /**
   * The script is one statement with semicolons inside, so it must not be split by them.
   */
  private void runScript() {
    ResourceDatabasePopulator populator = new ResourceDatabasePopulator(new FileSystemResource(script));
    populator.setSeparator(ScriptUtils.EOF_STATEMENT_SEPARATOR);
    populator.execute(dataSource);
  }

  /**
   * Stops the plugin. First it removes the listeners, so nothing new comes in. Then the tasks, the analysis and the queue
   * give up what they hold and write it to the log. This order follows the way of a launch from one part to the next. The
   * messages that are on their way get a little time for the answer of Telegram. After that everything that is not sent is
   * left to the next start.
   */
  void stop() {
    listeners.forEach(events::removeApplicationListener);
    secretsWatch.stop();
    launchWatch.stop();
    launchListener.close();
    analysisWaiter.close();
    messageQueue.close();
    finishSending();
    releaseLaunches();
    reading.shutdownNow();
    sending.shutdownNow();
  }

  /**
   * Uses a thread of its own: this one may be in a transaction of ReportPortal, and an error would spoil it.
   */
  private void releaseLaunches() {
    Thread thread = new Thread(journal::release, "telegram-plugin-release");
    thread.setDaemon(true);
    thread.start();
    try {
      thread.join(STOP_TIMEOUT.toMillis());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  private void finishSending() {
    sending.shutdown();
    try {
      sending.awaitTermination(STOP_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }
}
