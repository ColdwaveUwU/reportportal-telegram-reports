package com.epam.reportportal.extension.telegram.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import com.epam.reportportal.extension.telegram.rule.RuleSettings.Address;
import com.epam.reportportal.extension.telegram.rule.RuleSettings.Content;
import com.epam.reportportal.extension.telegram.rule.RuleSettings.Triage;
import com.epam.reportportal.extension.telegram.template.MessageStyle;
import java.util.List;
import org.junit.jupiter.api.Test;

class RuleSettingsTest {

  private static final Content CONTENT = new Content("{name}", List.of("branch"), MessageStyle.of("", "ru", ""),
      new Triage(true, "check", "done"));

  @Test
  void wholeTextHasNothingToCopy() {
    assertEquals(new Content("done", CONTENT.comparedBy(), CONTENT.style(), new Triage(false, "", "")),
        CONTENT.withWholeText("done"));
  }

  @Test
  void takesAnotherTemplate() {
    assertEquals(new Content("{number}", CONTENT.comparedBy(), CONTENT.style(), CONTENT.triage()),
        CONTENT.withTemplate("{number}"));
    assertSame(CONTENT, CONTENT.withTemplate(" "));
  }

  @Test
  void namesWhatAddressLacks() {
    String token = "The rule has no bot token: set it in Project Settings - Telegram";
    String chat = "The rule has no chat: set it in Project Settings - Telegram";
    assertEquals(List.of(), new Address("-1", "1:key").findGaps());
    assertEquals(List.of(token), new Address("-1", "").findGaps());
    assertEquals(List.of(token, chat), new Address("", "").findGaps());
  }
}
