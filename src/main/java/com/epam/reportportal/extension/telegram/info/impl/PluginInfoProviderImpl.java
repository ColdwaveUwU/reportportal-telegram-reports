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
import java.util.List;
import java.util.Map;
import java.util.Properties;

public class PluginInfoProviderImpl implements PluginInfoProvider {

  private static final String BINARY_DATA_KEY = "binaryData";
  private static final String DESCRIPTION_KEY = "description";

  private static final String METADATA_KEY = "metadata";

  private static final String DISABLED_TOOLTIP_KEY = "disabledPluginTooltip";
  private static final String RULE_DESCRIPTION_KEY = "ruleDescription";
  private static final String RULE_FIELDS_KEY = "ruleFields";

  public static final String DOCUMENTATION_LINK = "https://github.com/ColdwaveUwU/reportportal-telegram-reports#readme";

  /**
   * ReportPortal puts it into a paragraph 600px wide and hides all after the third line under "Show more". Its styles take
   * the look of lists and of bold text away, so what is needed of it is written here.
   */
  private static final String PLUGIN_DESCRIPTION = """
      <span style="display:block">Sends the results of launches to Telegram by the rules of a project.</span>
      <span style="display:block">Nothing to set up here: open a project, then \
      <span style="font-family:OpenSans-Semibold,sans-serif">Project Settings → Telegram</span>.</span>
      <span style="display:block"><a href="%s" target="_blank" rel="noopener noreferrer" style="color:#1a9cb0">\
      Documentation</a></span>
      <span style="display:block;margin-top:12px;font-family:OpenSans-Semibold,sans-serif">In every rule</span>
      <span style="display:block">• a chat and a bot of its own</span>
      <span style="display:block">• a message by a template, with a live preview on a real launch</span>
      <span style="display:block">• a condition to send by, such as {passingRate} &lt; 95 or {newFailures} &gt; 0</span>
      <span style="display:block">• new failures and fixed tests since the previous launch</span>
      <span style="display:block;margin-top:12px">A message is sent after the auto-analysis of a launch, or by hand \
      from the list of launches.</span>
      <span style="display:block;margin-top:12px;color:#777">Based on plugin-telegram by EPAM Systems. Not an official \
      plugin of ReportPortal.</span>
      """.formatted(DOCUMENTATION_LINK);

  /**
   * In place of the text for the notification group, which is about the invitations of new users.
   */
  private static final String DISABLED_TOOLTIP =
      "While Telegram Reports is off, it sends nothing and has no tab in Project Settings. The rules stay in the projects";

  /**
   * One line: there is no room for the second above the rules.
   */
  private static final String RULE_DESCRIPTION =
      "The bot token, the message, the condition and the preview are on the Telegram tab of these settings";

  /**
   * What the rules on the Notifications page of a project show and change. The values are shown there as they are, so the
   * token of the bot is not among them.
   */
  private static final List<Map<String, Object>> RULE_FIELDS = List.of(
      Map.of("name", "chatId", "label", "Chat", "type", "text", "required", true, "placeholder", "-1001234567890",
          "description", "Set the bot token and the message on the Telegram tab: nothing is sent without the token",
          "validation", Map.of("regex", "^ *(-?\\d+|@\\w+) *$", "errorMessage",
              "The chat is a number, such as -1001234567890, or @channel")),
      Map.of("name", "condition", "label", "Condition (replaces \"In case\")", "type", "multilineText", "required", false,
          "placeholder", "{passingRate} < 95 or {newFailures} > 0",
          "description", "One that is not understood sends always: the Telegram tab checks it"));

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
   * ReportPortal shows the rules of a plugin of the notification group on the Notifications page of a project as well. That
   * cannot be switched off, so the page is given little to change and names the tab of the plugin, where everything is.
   */
  @Override
  public IntegrationType provide(IntegrationType integrationType) {
    integrationType.setIntegrationGroup(IntegrationGroupEnum.NOTIFICATION);
    loadBinaryDataInfo(integrationType);
    updateTexts(integrationType);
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

  private void updateTexts(IntegrationType integrationType) {
    Map<String, Object> details = integrationType.getDetails().getDetails();
    details.put(DESCRIPTION_KEY, PLUGIN_DESCRIPTION);
    details.put(DISABLED_TOOLTIP_KEY, DISABLED_TOOLTIP);
    details.put(RULE_DESCRIPTION_KEY, RULE_DESCRIPTION);
    details.put(RULE_FIELDS_KEY, RULE_FIELDS);
  }

  private void updateMetadata(IntegrationType integrationType) {
    Map<String, Object> details = integrationType.getDetails().getDetails();
    details.put(METADATA_KEY, PLUGIN_METADATA);
  }
}
