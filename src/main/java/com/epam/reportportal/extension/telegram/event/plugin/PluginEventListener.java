/*
 * Modified: part of reportportal-telegram-reports, based on plugin-telegram 1.1.0 by EPAM Systems.
 */
package com.epam.reportportal.extension.telegram.event.plugin;

import com.epam.reportportal.extension.event.PluginEvent;
import com.epam.reportportal.extension.telegram.info.PluginInfo;
import com.epam.ta.reportportal.dao.IntegrationTypeRepository;
import org.springframework.context.ApplicationListener;

/**
 * Saves the description of the plugin in ReportPortal when the plugin is loaded.
 *
 * @author Andrei Piankouski
 */
public class PluginEventListener implements ApplicationListener<PluginEvent> {

  private static final String LOAD_KEY = "load";

  private final IntegrationTypeRepository integrationTypeRepository;
  private final PluginInfo info;

  public PluginEventListener(IntegrationTypeRepository integrationTypeRepository, PluginInfo info) {
    this.integrationTypeRepository = integrationTypeRepository;
    this.info = info;
  }

  @Override
  public void onApplicationEvent(PluginEvent event) {
    if (PluginInfo.ID.equals(event.getPluginId()) && LOAD_KEY.equals(event.getType())) {
      integrationTypeRepository.findByName(PluginInfo.ID)
          .ifPresent(type -> integrationTypeRepository.save(info.describe(type)));
    }
  }
}
