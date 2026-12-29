package com.epam.reportportal.extension.telegram.info;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.ta.reportportal.entity.enums.IntegrationGroupEnum;
import com.epam.ta.reportportal.entity.integration.IntegrationType;
import com.epam.ta.reportportal.entity.integration.IntegrationTypeDetails;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PluginInfoTest {

  private final IntegrationType type = provide();
  private final Map<String, Object> details = type.getDetails().getDetails();

  @Test
  void namesItselfToReportPortal() {
    assertEquals(Map.of("name", "Telegram Reports", "documentationLink", PluginInfo.DOCUMENTATION_LINK, "allowedCommands",
        List.of(), "commonCommands", List.of("one")), new PluginInfo(Path.of("")).getParams(List.of("one")));
  }

  @Test
  void isAmongNotifications() {
    assertEquals(IntegrationGroupEnum.NOTIFICATION, type.getIntegrationGroup());
    assertEquals(Map.of("isIntegrationsAllowed", false), details.get("metadata"));
    assertEquals(Map.of("main", "main.js", "icon", "plugin-icon.svg", "metadata", "metadata.json"),
        details.get("binaryData"));
  }

  @Test
  void hasTextsForPagesOfReportPortal() {
    for (String text : List.of("description", "disabledPluginTooltip", "ruleDescription")) {
      assertFalse(String.valueOf(details.getOrDefault(text, "")).isBlank(), text);
    }
  }

  /**
   * ReportPortal stores the version and the file of the plugin among the same details.
   */
  @Test
  void keepsWhatReportPortalHasSaved() {
    assertEquals("1.0", details.get("version"));
  }

  /**
   * ReportPortal hides the text after the third line under "Show more".
   */
  @Test
  void saysAtOnceWhereItIsSetUp() {
    String[] lines = String.valueOf(details.get("description")).split("(?=<span style=\"display:block)");
    String shownAtOnce = String.join("", List.of(lines).subList(0, 3));
    assertTrue(shownAtOnce.contains("Project Settings → Telegram"), shownAtOnce);
    assertTrue(shownAtOnce.contains("href=\"" + PluginInfo.DOCUMENTATION_LINK + "\""), shownAtOnce);
  }

  /**
   * ReportPortal shows the values of these fields in the list of rules.
   */
  @Test
  void showsNoTokenAndNoChatOnNotificationsPage() {
    assertEquals(List.of("condition"), getRuleFields().stream().map(field -> field.get("name")).toList());
  }

  @SuppressWarnings("unchecked")
  private List<Map<String, Object>> getRuleFields() {
    return (List<Map<String, Object>>) details.get("ruleFields");
  }

  private static IntegrationType provide() {
    IntegrationType type = new IntegrationType();
    type.setDetails(new IntegrationTypeDetails());
    type.getDetails().setDetails(new HashMap<>(Map.of("version", "1.0", "binaryData", Map.of())));
    return new PluginInfo(Path.of("src/main/resources")).describe(type);
  }
}
