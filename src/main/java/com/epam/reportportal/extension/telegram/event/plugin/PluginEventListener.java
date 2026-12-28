/*
 * Modified: part of reportportal-telegram-reports, based on plugin-telegram 1.1.0 by EPAM Systems.
 */
package com.epam.reportportal.extension.telegram.event.plugin;

import com.epam.reportportal.extension.event.PluginEvent;
import com.epam.reportportal.extension.telegram.info.PluginInfoProvider;
import com.epam.ta.reportportal.dao.IntegrationTypeRepository;
import org.springframework.context.ApplicationListener;

/**
 * Saves what ReportPortal shows about the plugin when the plugin is loaded.
 *
 * @author Andrei Piankouski
 */
public class PluginEventListener implements ApplicationListener<PluginEvent> {

  private static final String LOAD_KEY = "load";

  private final String pluginId;
  private final IntegrationTypeRepository integrationTypeRepository;
  private final PluginInfoProvider pluginInfoProvider;

  public PluginEventListener(String pluginId, IntegrationTypeRepository integrationTypeRepository,
      PluginInfoProvider pluginInfoProvider) {
    this.pluginId = pluginId;
    this.integrationTypeRepository = integrationTypeRepository;
    this.pluginInfoProvider = pluginInfoProvider;
  }

  @Override
  public void onApplicationEvent(PluginEvent event) {
    if (pluginId.equals(event.getPluginId()) && LOAD_KEY.equals(event.getType())) {
      integrationTypeRepository.findByName(pluginId)
          .ifPresent(type -> integrationTypeRepository.save(pluginInfoProvider.provide(type)));
    }
  }
}
