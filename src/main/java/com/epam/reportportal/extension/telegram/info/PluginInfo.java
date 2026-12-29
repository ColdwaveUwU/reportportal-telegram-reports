/*
 * Modified: part of reportportal-telegram-reports, based on plugin-telegram 1.1.0 by EPAM Systems.
 */
package com.epam.reportportal.extension.telegram.info;

import com.epam.reportportal.extension.ReportPortalExtensionPoint;
import com.epam.reportportal.rules.exception.ErrorType;
import com.epam.reportportal.rules.exception.ReportPortalException;
import com.epam.ta.reportportal.entity.enums.IntegrationGroupEnum;
import com.epam.ta.reportportal.entity.integration.IntegrationType;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Collectors;

/**
 * The name, the description and the other data that ReportPortal shows about the plugin.
 *
 * @author <a href="mailto:ivan_budayeu@epam.com">Ivan Budayeu</a>
 */
public class PluginInfo {

  /**
   * The same id as in {@code gradle.properties} and in the metadata of the page.
   */
  public static final String ID = "telegram";

  static final String DOCUMENTATION_LINK = "https://github.com/ColdwaveUwU/reportportal-telegram-reports#readme";

  private static final String NAME = "Telegram Reports";

  /**
   * ReportPortal puts this text into a paragraph 600px wide and hides everything after the third line under "Show more". Its
   * styles reset lists and bold text, so the text has inline styles.
   */
  private static final String DESCRIPTION = """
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
      <span style="display:block">• a text to copy for the triage, and a reply to the message when it is done</span>
      <span style="display:block;margin-top:12px">A message is sent by hand from the list of launches, or after the \
      auto-analysis of a launch when Auto-report is on.</span>
      <span style="display:block;margin-top:12px;color:#777">Based on plugin-telegram by EPAM Systems. Not an official \
      plugin of ReportPortal.</span>
      """.formatted(DOCUMENTATION_LINK);

  /**
   * Replaces the default text of the notification group, which is about invitations of new users.
   */
  private static final String DISABLED_TOOLTIP =
      "While Telegram Reports is off, it sends nothing and has no tab in Project Settings. The rules stay in the projects";

  /**
   * Keep it on one line: the page has no room for a second line above the rules.
   */
  private static final String RULE_DESCRIPTION =
      "Set the chat and the bot token on the Telegram tab, nothing is sent without them; Auto-report is there too";

  /**
   * The fields of a rule on the Notifications page of a project. The page shows the saved values to every user of the
   * project, so the chat and the bot token must not be here.
   */
  private static final List<Map<String, Object>> RULE_FIELDS = List.of(
      Map.of("name", "condition", "label", "Condition (replaces \"In case\")", "type", "multilineText", "required", false,
          "placeholder", "{passingRate} < 95 or {newFailures} > 0",
          "description", "One that is not understood sends always: the Telegram tab checks it"));

  private static final Map<String, Object> METADATA = Map.of("isIntegrationsAllowed", false);

  /**
   * The file with the list of the page files.
   */
  private static final String FILES = "binary-data.properties";

  private final Path resources;

  /**
   * @param resources the folder where ReportPortal has unpacked the resources of the plugin
   */
  public PluginInfo(Path resources) {
    this.resources = resources;
  }

  /**
   * @param commands the names of all the commands
   */
  public Map<String, Object> getParams(Collection<String> commands) {
    return Map.of("name", NAME, "documentationLink", DOCUMENTATION_LINK, ReportPortalExtensionPoint.ALLOWED_COMMANDS,
        List.of(), ReportPortalExtensionPoint.COMMON_COMMANDS, List.copyOf(commands));
  }

  /**
   * Fills in the description of the plugin.
   *
   * <p>ReportPortal shows the rules of every plugin of the notification group on the Notifications page too. This cannot be
   * switched off. So the page has only one field to change and points to the tab of the plugin.
   *
   * @return the same type
   */
  public IntegrationType describe(IntegrationType type) {
    type.setIntegrationGroup(IntegrationGroupEnum.NOTIFICATION);
    type.getDetails().getDetails().putAll(Map.of("binaryData", readFiles(), "metadata", METADATA, "description", DESCRIPTION,
        "disabledPluginTooltip", DISABLED_TOOLTIP, "ruleDescription", RULE_DESCRIPTION, "ruleFields", RULE_FIELDS));
    return type;
  }

  /**
   * Reads the list every time: the list that another version of the plugin has saved may be out of date.
   */
  private Map<String, String> readFiles() {
    Properties files = new Properties();
    try (InputStream input = Files.newInputStream(resources.resolve(FILES))) {
      files.load(input);
    } catch (IOException e) {
      throw new ReportPortalException(ErrorType.UNABLE_TO_LOAD_BINARY_DATA, e.getMessage());
    }
    return files.stringPropertyNames().stream().collect(Collectors.toMap(name -> name, files::getProperty));
  }
}
