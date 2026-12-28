package com.epam.reportportal.extension.telegram.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.analysis.AnalysisWaiter.Waiting;
import com.epam.reportportal.extension.telegram.template.MessageStyle;
import com.epam.ta.reportportal.entity.project.email.SenderCase;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RuleSettingsTest {

  @Test
  void readsHowValuesAreWritten() {
    assertEquals(MessageStyle.of("+03:00", "ru", "- {name}"),
        RuleSettings.of(Map.of("timeZone", " +03:00 ", "language", "ru", "failureLine", "- {name}")).style());
    assertEquals(MessageStyle.DEFAULT, RuleSettings.of(Map.of("timeZone", "", "language", " ", "failureLine", "")).style());
  }

  @Test
  void readsDetailsOfRule() {
    RuleSettings settings = RuleSettings.of(Map.of("chatId", " @reports ", "apiKey", "key", "messageTemplate", "{name}\n",
        "automatic", true, "condition", "{fixed} > 0", "comparedBy", List.of("suite", "branch?"), "analysisQuietMinutes", 0.5,
        "analysisLimitMinutes", "10", "telegramOptions", Map.of("disable_notification", true)));

    assertEquals(new RuleSettings("@reports", "key", "{name}\n", true, "{fixed} > 0", List.of("suite", "branch?"),
        new Waiting(Duration.ofSeconds(30), Duration.ofMinutes(10)), MessageStyle.DEFAULT,
        Map.of("disable_notification", true)), settings);
  }

  @Test
  void hasDefaultsForRuleSavedBeforeSettings() {
    RuleSettings settings = RuleSettings.of(Map.of("chatId", -100123L, "apiKey", "key"));

    assertEquals(new RuleSettings("-100123", "key", "", false, "", List.of("platform", "provider", "version?"),
        new Waiting(Duration.ofMinutes(3), Duration.ofMinutes(30)), MessageStyle.DEFAULT, Map.of()), settings);
    assertEquals(List.of(), RuleSettings.of(Map.of("comparedBy", List.of())).comparedBy());
    assertEquals(RuleSettings.of(Map.of()), RuleSettings.of(new SenderCase()));
  }

  @Test
  void isAutomaticOnlyWhenItSaysSo() {
    for (Object on : new Object[]{true, "true", " true "}) {
      assertTrue(RuleSettings.of(Map.of("automatic", on)).isAutomatic(), String.valueOf(on));
    }
    for (Object off : new Object[]{false, "false", "", "yes", 1, null}) {
      assertFalse(RuleSettings.of(Collections.singletonMap("automatic", off)).isAutomatic(), String.valueOf(off));
    }
    RuleSettings automatic = RuleSettings.of(Map.of("automatic", true));
    assertTrue(automatic.withTemplate("{number}").isAutomatic());
    assertTrue(automatic.withAddress("1", "key").isAutomatic());
  }

  @Test
  void takesAnotherTemplate() {
    RuleSettings settings = RuleSettings.of(Map.of("messageTemplate", "{name}"));

    assertEquals("{number}", settings.withTemplate("{number}").template());
    assertSame(settings, settings.withTemplate(" "));
  }
}
