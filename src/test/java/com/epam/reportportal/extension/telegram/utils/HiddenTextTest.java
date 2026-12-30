package com.epam.reportportal.extension.telegram.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class HiddenTextTest {

  private static final String KEY = "AAfake-0123456789_abcdefghijklmnopq";

  @Test
  void hidesWholeSecretAndItsParts() {
    assertEquals("a *** b *** c", HiddenText.hide("a " + KEY + " b " + KEY + " c", KEY));
    assertEquals("***...", HiddenText.hide(KEY.substring(0, 20) + "...", KEY));
    assertEquals("...***", HiddenText.hide("..." + KEY.substring(9), KEY));
    assertEquals("***", HiddenText.hide(KEY.substring(3, 11), KEY));
    assertEquals("***", HiddenText.hide(KEY.toLowerCase(), KEY));
  }

  @Test
  void hidesSecretThatIsWrittenWithCodes() {
    for (List<String> codes : List.of(List.of("%2D", "%5F"), List.of("%2d", "%5f"), List.of("%252D", "%25255F"),
        List.of("\\u002d", "\\\\u005F"), List.of("&#45;", "&#095;"), List.of("&#x2d;", "&#X5F;"))) {
      String written = KEY.replace("-", codes.get(0)).replace("_", codes.get(1));
      assertEquals("/bot1:***/", HiddenText.hide("/bot1:" + written + "/", KEY), written);
    }
    StringBuilder all = new StringBuilder();
    KEY.chars().forEach(symbol -> all.append('%').append(Integer.toHexString(symbol)));
    assertEquals("x***x", HiddenText.hide("x" + all + "x", KEY));
  }

  @Test
  void leavesEverythingElse() {
    for (String text : List.of("", "Bad Request: chat not found", "100% %41 &#65; \\u0041 % 🔥\n", KEY.substring(0, 7))) {
      assertEquals(text, HiddenText.hide(text, KEY));
    }
    assertEquals("text", HiddenText.hide("text", ""));
  }

  @Test
  void hidesShortSecretOnlyAsWholeWord() {
    assertEquals("{\"chat_id\":\"***\"} 2026-12-30 -15", HiddenText.hide("{\"chat_id\":\"-1\"} 2026-12-30 -15", "-1"));
    assertEquals("*** no @chats chat", HiddenText.hide("@chat no @chats chat", "@chat"));
  }
}
