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
import com.epam.reportportal.extension.PluginCommand;
import com.epam.reportportal.extension.ReportPortalExtensionPoint;
import com.epam.reportportal.extension.common.IntegrationTypeProperties;
import com.epam.reportportal.extension.event.PluginEvent;
import com.epam.reportportal.extension.telegram.analysis.AnalysisWaiter;
import com.epam.reportportal.extension.telegram.command.HideSecretsCommand;
import com.epam.reportportal.extension.telegram.command.PreviewMessageCommand;
import com.epam.reportportal.extension.telegram.command.SendReportCommand;
import com.epam.reportportal.extension.telegram.command.ShowChatsCommand;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparator;
import com.epam.reportportal.extension.telegram.event.launch.TelegramLaunchFinishEventListener;
import com.epam.reportportal.extension.telegram.event.plugin.PluginEventListener;
import com.epam.reportportal.extension.telegram.info.impl.PluginInfoProviderImpl;
import com.epam.reportportal.extension.telegram.rule.RuleSecrets;
import com.epam.reportportal.extension.telegram.rule.SecretsWatch;
import com.epam.reportportal.extension.telegram.rule.SenderCaseMatcher;
import com.epam.reportportal.extension.telegram.sender.MessageBuilder;
import com.epam.reportportal.extension.telegram.sender.MessageQueue;
import com.epam.reportportal.extension.telegram.sender.SentMessages;
import com.epam.reportportal.extension.telegram.sender.TelegramMessage;
import com.epam.reportportal.extension.telegram.sender.TelegramSender;
import com.epam.reportportal.extension.telegram.utils.MemoizingSupplier;
import com.epam.ta.reportportal.commons.ReportPortalUser;
import com.epam.ta.reportportal.dao.IntegrationTypeRepository;
import com.epam.ta.reportportal.dao.LaunchRepository;
import com.epam.ta.reportportal.dao.ProjectRepository;
import com.epam.ta.reportportal.dao.TestItemRepository;
import com.epam.ta.reportportal.dao.UserRepository;
import jakarta.annotation.PostConstruct;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.apache.commons.lang3.StringUtils;
import org.jasypt.encryption.pbe.StandardPBEStringEncryptor;
import org.pf4j.Extension;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationListener;
import org.springframework.context.event.ApplicationEventMulticaster;
import org.springframework.context.support.AbstractApplicationContext;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestTemplate;

/**
 * @author Andrei Piankouski
 */
@Extension
public class TelegramPluginExtension implements ReportPortalExtensionPoint, DisposableBean {

  private static final String PLUGIN_ID = "telegram";
  private static final String BINARY_DATA_PROPERTIES_FILE_ID = "binary-data.properties";

  private static final String DOCUMENTATION_LINK_FIELD = "documentationLink";

  /**
   * Not in the folder {@code scripts}, whose files the versions before run whatever they are: ReportPortal keeps the files
   * of a version when another one is put in its place.
   */
  private static final String SCRIPT = "database/telegram_switch.sql";

  private static final String DEFAULT_TEMPLATE = "message-template/template.txt";

  private static final String NAME_FIELD = "name";

  private static final String PLUGIN_NAME = "Telegram Reports";

  private static final Duration ANALYSIS_POLL = Duration.ofSeconds(15);

  private static final Duration SECRETS_POLL = Duration.ofMinutes(1);

  /**
   * Several, so that a chat Telegram is slow with does not hold the others up.
   */
  private static final int THREADS = 4;

  /**
   * A property of service-api, which its environment variable TELEGRAM_API_URL sets as well.
   */
  private static final String API_URL_PROPERTY = "telegram.api.url";
  private static final String API_URL = "https://api.telegram.org";

  private final Supplier<Map<String, CommonPluginCommand<?>>> commonPluginCommandMapping = new MemoizingSupplier<>(
      this::getCommonCommands);

  private final String resourcesDir;

  private final Supplier<ApplicationListener<PluginEvent>> pluginLoadedListener;

  private final Supplier<TelegramLaunchFinishEventListener> launchFinishEventListenerSupplier;

  private final Supplier<MessageBuilder> messageBuilderSupplier;

  private final Supplier<SenderCaseMatcher> senderCaseMatcher;

  private final Supplier<RuleSecrets> secretsSupplier;

  private final Supplier<TelegramSender> senderSupplier;

  private final Supplier<MessageQueue> messageQueueSupplier;

  private final Supplier<AnalysisWaiter> analysisWaiterSupplier;

  private final ScheduledExecutorService executor = Executors.newScheduledThreadPool(THREADS, action -> {
    Thread thread = new Thread(action, "telegram-plugin");
    thread.setDaemon(true);
    return thread;
  });

  @Autowired
  private IntegrationTypeRepository integrationTypeRepository;

  @Autowired
  private TestItemRepository testItemRepository;

  @Autowired
  private LaunchRepository launchRepository;

  @Autowired
  private ProjectRepository projectRepository;

  @Autowired
  private UserRepository userRepository;

  /**
   * What ReportPortal has for the passwords of integrations, the stronger of the two; both have the same key.
   */
  @Autowired
  private StandardPBEStringEncryptor encryptor;

  @Autowired
  private PlatformTransactionManager transactionManager;

  @Autowired
  private ApplicationContext applicationContext;

  @Autowired
  private DataSource dataSource;

  public TelegramPluginExtension(Map<String, Object> initParams) {
    resourcesDir = IntegrationTypeProperties.RESOURCES_DIRECTORY.getValue(initParams)
        .map(String::valueOf).orElse("");

    pluginLoadedListener = new MemoizingSupplier<>(
        () -> new PluginEventListener(PLUGIN_ID, integrationTypeRepository,
            new PluginInfoProviderImpl(resourcesDir, BINARY_DATA_PROPERTIES_FILE_ID)));

    senderCaseMatcher = new MemoizingSupplier<>(() -> new SenderCaseMatcher(testItemRepository));

    messageBuilderSupplier = new MemoizingSupplier<>(() -> new MessageBuilder(Path.of(resourcesDir, DEFAULT_TEMPLATE),
        new LaunchComparator(dataSource, id -> launchRepository.findById(id))::compare,
        id -> userRepository.findLoginById(id)));

    secretsSupplier = new MemoizingSupplier<>(() -> new RuleSecrets(encryptor));

    senderSupplier = new MemoizingSupplier<>(
        () -> new TelegramSender(messageBuilderSupplier.get(), secretsSupplier.get(),
            new SentMessages(dataSource, createTransaction()), createRestTemplate(),
            StringUtils.defaultIfBlank(applicationContext.getEnvironment().getProperty(API_URL_PROPERTY), API_URL)));

    messageQueueSupplier = new MemoizingSupplier<>(
        () -> new MessageQueue(this::renew, senderSupplier.get()::send, executor, System::nanoTime));

    analysisWaiterSupplier = new MemoizingSupplier<>(
        () -> new AnalysisWaiter(dataSource, executor, ANALYSIS_POLL, System::nanoTime));

    launchFinishEventListenerSupplier = new MemoizingSupplier<>(
        () -> new TelegramLaunchFinishEventListener(projectRepository, launchRepository, senderCaseMatcher.get(),
            senderSupplier.get(), messageQueueSupplier.get(), analysisWaiterSupplier.get(), createReadingTransaction(),
            executor));
  }

  private Optional<TelegramMessage> renew(TelegramMessage message) {
    return launchFinishEventListenerSupplier.get().renew(message);
  }

  /**
   * A transaction that writes nothing at its end: Hibernate takes every rule that was read for a changed one.
   */
  private TransactionTemplate createReadingTransaction() {
    TransactionTemplate transaction = createTransaction();
    transaction.setReadOnly(true);
    return transaction;
  }

  /**
   * One of its own, whatever is going on around it.
   */
  private TransactionTemplate createTransaction() {
    TransactionTemplate transaction = new TransactionTemplate(transactionManager);
    transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    return transaction;
  }

  private static RestTemplate createRestTemplate() {
    SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
    requestFactory.setConnectTimeout(Duration.ofSeconds(10));
    requestFactory.setReadTimeout(Duration.ofSeconds(30));
    return new RestTemplate(requestFactory);
  }

  private static ReportPortalUser getCurrentUser() {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    return authentication != null && authentication.getPrincipal() instanceof ReportPortalUser user ? user : null;
  }

  /**
   * The listeners and the watch come last: ReportPortal forgets an extension that has failed to start and makes another
   * one, and nothing would stop those of the first.
   */
  @PostConstruct
  public void createIntegration() {
    runScript();
    List<ApplicationListener<?>> listeners = getListeners();
    listeners.forEach(getEventMulticaster()::addApplicationListener);
    new SecretsWatch(secretsSupplier, dataSource).start(executor, SECRETS_POLL);
  }

  /**
   * The script is one statement for the database, which has semicolons inside.
   */
  private void runScript() {
    ResourceDatabasePopulator populator = new ResourceDatabasePopulator(
        new FileSystemResource(Path.of(resourcesDir, SCRIPT)));
    populator.setSeparator(ScriptUtils.EOF_STATEMENT_SEPARATOR);
    populator.execute(dataSource);
  }

  private List<ApplicationListener<?>> getListeners() {
    return List.of(pluginLoadedListener.get(), launchFinishEventListenerSupplier.get());
  }

  private ApplicationEventMulticaster getEventMulticaster() {
    return applicationContext.getBean(AbstractApplicationContext.APPLICATION_EVENT_MULTICASTER_BEAN_NAME,
        ApplicationEventMulticaster.class);
  }

  /**
   * What waits for a thread, for the analysis or for Telegram is given up and named in the log.
   */
  @Override
  public void destroy() {
    try {
      getListeners().forEach(getEventMulticaster()::removeApplicationListener);
    } finally {
      analysisWaiterSupplier.get().close();
      messageQueueSupplier.get().close();
      executor.shutdownNow();
      launchFinishEventListenerSupplier.get().close();
    }
  }

  @Override
  public Map<String, ?> getPluginParams() {
    Map<String, Object> params = new HashMap<>();
    params.put(NAME_FIELD, PLUGIN_NAME);
    params.put(ALLOWED_COMMANDS, new ArrayList<>());
    params.put(DOCUMENTATION_LINK_FIELD, PluginInfoProviderImpl.DOCUMENTATION_LINK);
    params.put(COMMON_COMMANDS, new ArrayList<>(commonPluginCommandMapping.get().keySet()));
    return params;
  }

  @Override
  public CommonPluginCommand getCommonCommand(String commandName) {
    return commonPluginCommandMapping.get().get(commandName);
  }

  @Override
  public PluginCommand getIntegrationCommand(String commandName) {
    return null;
  }

  private Map<String, CommonPluginCommand<?>> getCommonCommands() {
    HashMap<String, CommonPluginCommand<?>> pluginCommands = new HashMap<>();
    pluginCommands.put(PreviewMessageCommand.NAME,
        new PreviewMessageCommand(id -> launchRepository.findById(id), messageBuilderSupplier,
            TelegramPluginExtension::getCurrentUser));
    pluginCommands.put(SendReportCommand.NAME, createSendingCommand(false));
    pluginCommands.put(SendReportCommand.REPLY_NAME, createSendingCommand(true));
    pluginCommands.put(HideSecretsCommand.NAME,
        new HideSecretsCommand(secretsSupplier, TelegramPluginExtension::getCurrentUser));
    pluginCommands.put(ShowChatsCommand.NAME,
        new ShowChatsCommand(secretsSupplier, TelegramPluginExtension::getCurrentUser));
    return pluginCommands;
  }

  private SendReportCommand createSendingCommand(boolean isReply) {
    return new SendReportCommand(() -> projectRepository, () -> launchRepository, senderCaseMatcher,
        messageBuilderSupplier, senderSupplier, secretsSupplier, TelegramPluginExtension::getCurrentUser,
        createReadingTransaction(), isReply);
  }
}
