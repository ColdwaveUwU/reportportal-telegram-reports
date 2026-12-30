package com.epam.reportportal.extension.telegram.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.rule.RuleSettings.Address;
import com.epam.reportportal.extension.telegram.rule.RuleSettings.AutoReport;
import com.epam.reportportal.extension.telegram.rule.RuleSettings.Content;
import com.epam.reportportal.extension.telegram.rule.RuleSettings.Triage;
import com.epam.reportportal.extension.telegram.template.MessageStyle;
import com.epam.ta.reportportal.entity.project.email.SenderCase;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RuleDetailsTest {

  private static final Triage NO_TRIAGE = new Triage(false, "", "");

  @Test
  void readsHowValuesAreWritten() {
    assertEquals(MessageStyle.of("+03:00", "ru", "- {name}"),
        RuleDetails.read(Map.of("timeZone", " +03:00 ", "language", "ru", "failureLine", "- {name}")).content().style());
    assertEquals(MessageStyle.DEFAULT,
        RuleDetails.read(Map.of("timeZone", "", "language", " ", "failureLine", "")).content().style());
  }

  @Test
  void readsDetailsOfRule() {
    RuleSettings settings = RuleDetails.read(Map.of("chatId", " @reports ", "apiKey", "key", "messageTemplate", "{name}\n",
        "passedTemplate", " ok ", "condition", "{fixed} > 0", "comparedBy", List.of("suite", "branch?"),
        "telegramOptions", Map.of("disable_notification", true)));
    assertTrue(RuleDetails.read(Map.of("automatic", true)).autoReport().isOn());

    assertEquals(new RuleSettings(new Address("@reports", "key"),
        new AutoReport(false, "{fixed} > 0"),
        new Content("{name}\n", " ok ", List.of("suite", "branch?"), MessageStyle.DEFAULT, NO_TRIAGE),
        Map.of("disable_notification", true)), settings);
  }

  @Test
  void hasDefaultsForRuleSavedBeforeSettings() {
    RuleSettings settings = RuleDetails.read(Map.of("chatId", -100123L, "apiKey", "key"));

    assertEquals(new RuleSettings(new Address("-100123", "key"),
        new AutoReport(false, ""),
        new Content("", "", List.of("platform", "provider", "version?"), MessageStyle.DEFAULT, NO_TRIAGE), Map.of()),
        settings);
    assertEquals(List.of(), RuleDetails.read(Map.of("comparedBy", List.of())).content().comparedBy());
    assertEquals(RuleDetails.read(Map.of()), RuleDetails.read(new SenderCase()));
  }

  @Test
  void readsValuesOfAnyType() {
    assertEquals(List.of("1", "true", "null"),
        RuleDetails.read(Map.of("comparedBy", Arrays.asList(1, true, null))).content().comparedBy());
    assertEquals("  {name}\n", RuleDetails.read(Map.of("failureLine", "  {name}\n")).content().style().failureLine());
    assertEquals("pt-BR", RuleDetails.describe(RuleDetails.read(Map.of("language", "pt-BR"))).get("language"));
  }

  @Test
  void isAutomaticOnlyWhenItSaysSo() {
    for (Object on : new Object[]{true, "true", " true "}) {
      assertTrue(RuleDetails.read(Map.of("automatic", on)).autoReport().isOn(), String.valueOf(on));
    }
    for (Object off : new Object[]{false, "false", "", "yes", 1, null}) {
      assertFalse(RuleDetails.read(Collections.singletonMap("automatic", off)).autoReport().isOn(), String.valueOf(off));
    }
    RuleSettings automatic = RuleDetails.read(Map.of("automatic", true));
    assertTrue(automatic.withAddress(new Address("1", "key")).autoReport().isOn());
  }

  @Test
  void hasTriageOnlyWhenItSaysSo() {
    Map<String, Object> texts = Map.of("triageText", " check {link}\n", "triageReply", "done {name}");
    assertEquals(NO_TRIAGE, RuleDetails.read(texts).content().triage());

    Map<String, Object> details = new HashMap<>(texts);
    details.put("triage", "true");
    RuleSettings settings = RuleDetails.read(details);
    Triage triage = new Triage(true, "check {link}", "done {name}");
    assertEquals(triage, settings.content().triage());
    assertEquals(triage, settings.content().withTemplate("{number}").triage());
    assertEquals(triage, settings.withAddress(new Address("1", "key")).content().triage());
    assertEquals(new Triage(true, "", ""), RuleDetails.read(Map.of("triage", true)).content().triage());
  }
}
