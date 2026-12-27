/*
 * Modified: part of reportportal-telegram-reports, based on plugin-telegram 1.1.0 by EPAM Systems.
 */
package com.epam.reportportal.extension.telegram.info.impl;

import com.epam.reportportal.extension.telegram.info.PluginInfoProvider;
import com.epam.reportportal.rules.exception.ErrorType;
import com.epam.reportportal.rules.exception.ReportPortalException;
import com.epam.ta.reportportal.entity.enums.IntegrationGroupEnum;
import com.epam.ta.reportportal.entity.integration.IntegrationType;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;

public class PluginInfoProviderImpl implements PluginInfoProvider {

  private static final String BINARY_DATA_KEY = "binaryData";
  private static final String DESCRIPTION_KEY = "description";

  private static final String METADATA_KEY = "metadata";

  private static final String PLUGIN_DESCRIPTION =
      "Reinforce your ReportPortal instance with Telegram integration. Be informed about test result finish in real time in your Telegram channel.";

  public static final Map<String, Object> PLUGIN_METADATA = new HashMap<>();

  static {
    PLUGIN_METADATA.put("isIntegrationsAllowed", false);
  }

  private final String resourcesDir;
  private final String propertyFile;

  public PluginInfoProviderImpl(String resourcesDir, String propertyFile) {
    this.resourcesDir = resourcesDir;
    this.propertyFile = propertyFile;
  }

  /**
   * The plugin is not in the notification group: ReportPortal would show the rules on its Notifications page as well, and
   * their only place is the tab of the plugin.
   */
  @Override
  public IntegrationType provide(IntegrationType integrationType) {
    integrationType.setIntegrationGroup(IntegrationGroupEnum.OTHER);
    loadBinaryDataInfo(integrationType);
    updateDescription(integrationType);
    updateMetadata(integrationType);
    return integrationType;
  }

  /**
   * Reads the list of the files every time: the one an earlier version of the plugin saved has no settings tab.
   */
  private void loadBinaryDataInfo(IntegrationType integrationType) {
    try (InputStream propertiesStream = Files.newInputStream(Paths.get(resourcesDir, propertyFile))) {
      Properties binaryDataProperties = new Properties();
      binaryDataProperties.load(propertiesStream);
      Map<String, String> binaryDataInfo = new HashMap<>();
      binaryDataProperties.stringPropertyNames()
          .forEach(name -> binaryDataInfo.put(name, binaryDataProperties.getProperty(name)));
      integrationType.getDetails().getDetails().put(BINARY_DATA_KEY, binaryDataInfo);
    } catch (IOException ex) {
      throw new ReportPortalException(ErrorType.UNABLE_TO_LOAD_BINARY_DATA, ex.getMessage());
    }
  }

  private void updateDescription(IntegrationType integrationType) {
    Map<String, Object> details = integrationType.getDetails().getDetails();
    details.put(DESCRIPTION_KEY, PLUGIN_DESCRIPTION);
  }

  private void updateMetadata(IntegrationType integrationType) {
    Map<String, Object> details = integrationType.getDetails().getDetails();
    details.put(METADATA_KEY, PLUGIN_METADATA);
  }
}
