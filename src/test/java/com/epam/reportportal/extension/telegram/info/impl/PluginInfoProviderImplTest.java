package com.epam.reportportal.extension.telegram.info.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.ta.reportportal.entity.enums.IntegrationGroupEnum;
import com.epam.ta.reportportal.entity.integration.IntegrationType;
import com.epam.ta.reportportal.entity.integration.IntegrationTypeDetails;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class PluginInfoProviderImplTest {

  private final IntegrationType type = provide();
  private final Map<String, Object> details = type.getDetails().getDetails();

  @Test
  void isAmongNotifications() {
    assertEquals(IntegrationGroupEnum.NOTIFICATION, type.getIntegrationGroup());
    assertEquals(Map.of("isIntegrationsAllowed", false), details.get("metadata"));
    assertEquals(Map.of("main", "main.js", "icon", "plugin-icon.svg", "metadata", "metadata.json"),
        details.get("binaryData"));
  }

  /**
   * ReportPortal hides the text after the third line under "Show more".
   */
  @Test
  void saysAtOnceWhereItIsSetUp() {
    String[] lines = String.valueOf(details.get("description")).split("(?=<span style=\"display:block)");
    String shownAtOnce = String.join("", List.of(lines).subList(0, 3));
    assertTrue(shownAtOnce.contains("Project Settings → Telegram"), shownAtOnce);
    assertTrue(shownAtOnce.contains("href=\"" + PluginInfoProviderImpl.DOCUMENTATION_LINK + "\""), shownAtOnce);
  }

  /**
   * ReportPortal shows the values of these fields in the list of the rules.
   */
  @Test
  void showsNoTokenOnNotificationsPage() {
    assertEquals(List.of("chatId", "condition"), getRuleFields().stream().map(field -> field.get("name")).toList());
  }

  /**
   * The flag makes {@code \s} take a non-breaking space, as it does in the browser, where the pattern is used.
   */
  @Test
  void takesTheSameChatsAsTheTab() {
    Pattern chat = Pattern.compile(String.valueOf(((Map<?, ?>) getRuleFields().get(0).get("validation")).get("regex")),
        Pattern.UNICODE_CHARACTER_CLASS);
    for (String right : List.of("-1001234567890", "42", "@reports", " @reports ")) {
      assertTrue(chat.matcher(right).find(), right);
    }
    for (String wrong : List.of("", "undefined", "reports", "@", "-100 1", "\u00a0-1001234567890",
        "https://t.me/reports")) {
      assertFalse(chat.matcher(wrong).find(), wrong);
    }
  }

  @SuppressWarnings("unchecked")
  private List<Map<String, Object>> getRuleFields() {
    return (List<Map<String, Object>>) details.get("ruleFields");
  }

  private static IntegrationType provide() {
    IntegrationType type = new IntegrationType();
    type.setDetails(new IntegrationTypeDetails());
    type.getDetails().setDetails(new HashMap<>());
    return new PluginInfoProviderImpl("src/main/resources", "binary-data.properties").provide(type);
  }
}
