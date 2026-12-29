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
import com.epam.reportportal.extension.telegram.info.PluginInfo;
import com.epam.ta.reportportal.dao.IntegrationTypeRepository;
import com.epam.ta.reportportal.dao.LaunchRepository;
import com.epam.ta.reportportal.dao.ProjectRepository;
import com.epam.ta.reportportal.dao.TestItemRepository;
import com.epam.ta.reportportal.dao.UserRepository;
import jakarta.annotation.PostConstruct;
import jakarta.persistence.EntityManagerFactory;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import javax.sql.DataSource;
import org.jasypt.encryption.pbe.StandardPBEStringEncryptor;
import org.pf4j.Extension;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * The entry point of the plugin. ReportPortal creates it, sets the fields, calls {@link #start} and only then asks for the
 * commands.
 *
 * @author Andrei Piankouski
 */
@Extension
public class TelegramPluginExtension implements ReportPortalExtensionPoint, DisposableBean {

  private final Path resources;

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

  @Autowired
  private StandardPBEStringEncryptor encryptor;

  @Autowired
  private PlatformTransactionManager transactionManager;

  @Autowired
  private EntityManagerFactory entityManagerFactory;

  @Autowired
  private DataSource dataSource;

  @Autowired
  private ApplicationContext applicationContext;

  /**
   * Empty until the plugin has started.
   */
  private Optional<PluginParts> parts = Optional.empty();

  public TelegramPluginExtension(Map<String, Object> initParams) {
    resources = Path.of(IntegrationTypeProperties.RESOURCES_DIRECTORY.getValue(initParams).map(String::valueOf).orElse(""));
  }

  @PostConstruct
  public void start() {
    PluginParts created = new PluginParts(resources, new ReportPortalBeans(integrationTypeRepository, testItemRepository,
        launchRepository, projectRepository, userRepository, encryptor, transactionManager, entityManagerFactory, dataSource,
        applicationContext));
    created.start();
    parts = Optional.of(created);
  }

  @Override
  public void destroy() {
    parts.ifPresent(PluginParts::stop);
  }

  @Override
  public Map<String, ?> getPluginParams() {
    return new PluginInfo(resources).getParams(getCommands().keySet());
  }

  @Override
  public CommonPluginCommand<?> getCommonCommand(String commandName) {
    return getCommands().get(commandName);
  }

  private Map<String, CommonPluginCommand<?>> getCommands() {
    return parts.map(PluginParts::getCommands).orElse(Map.of());
  }

  /**
   * Commands of an integration are not supported. ReportPortal expects null in this case.
   */
  @Override
  public PluginCommand<?> getIntegrationCommand(String commandName) {
    return null;
  }
}
