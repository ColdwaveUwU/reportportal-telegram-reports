package com.epam.reportportal.extension.telegram.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.rule.RuleSettings.Address;
import com.epam.reportportal.extension.telegram.rule.RuleSettings.Content;
import com.epam.reportportal.extension.telegram.rule.RuleSettings.Triage;
import com.epam.reportportal.extension.telegram.template.MessageStyle;
import com.epam.ta.reportportal.entity.enums.StatusEnum;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RuleSettingsTest {

  private static final Content CONTENT = new Content("{name}", "", List.of("branch"), MessageStyle.of("", "ru", ""),
      new Triage(true, "check", "done"));

  @Test
  void wholeTextHasNothingToCopy() {
    assertEquals(new Content("done", "", CONTENT.comparedBy(), CONTENT.style(), new Triage(false, "", "")),
        CONTENT.withWholeText("done"));
  }

  @Test
  void takesAnotherTemplate() {
    assertEquals(new Content("{number}", "", CONTENT.comparedBy(), CONTENT.style(), CONTENT.triage()),
        CONTENT.withTemplate("{number}"));
    assertSame(CONTENT, CONTENT.withTemplate(" "));
  }

  @Test
  void hasMessageOfItsOwnForPassedLaunch() {
    Content both = new Content("{name}", "passed", CONTENT.comparedBy(), CONTENT.style(), CONTENT.triage());
    assertEquals(CONTENT.withWholeText("passed"), both.chooseFor(StatusEnum.PASSED));
    for (StatusEnum status : new StatusEnum[]{StatusEnum.FAILED, StatusEnum.STOPPED, null}) {
      assertSame(both, both.chooseFor(status));
    }
    assertSame(CONTENT, CONTENT.chooseFor(StatusEnum.PASSED));
    assertEquals(CONTENT.withWholeText("now"), both.withTemplate("now").chooseFor(StatusEnum.PASSED));
  }

  @Test
  void namesWhatAddressLacks() {
    String token = "The rule has no bot token: set it in Project Settings - Telegram";
    String chat = "The rule has no chat: set it in Project Settings - Telegram";
    assertEquals(List.of(), new Address("-1", "1:key").findGaps());
    assertEquals(List.of(token), new Address("-1", "").findGaps());
    assertEquals(List.of(token, chat), new Address("", "").findGaps());
  }

  /**
   * The settings of a message have the decrypted address, and a record tells all its fields.
   */
  @Test
  void isNamedWithoutAddress() {
    Address address = new Address("-100500", "1:secret");
    for (String text : List.of(address.toString(), RuleDetails.read(Map.of("chatId", "-100500", "apiKey", "1:secret"))
        .toString())) {
      assertTrue(!text.contains("100500") && !text.contains("secret"), text);
    }
  }
}
