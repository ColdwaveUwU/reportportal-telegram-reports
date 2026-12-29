package com.epam.reportportal.extension.telegram.template;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

class HtmlProblemsTest {

  @Test
  void namesWhatTelegramRefuses() {
    assertEquals(List.of("unsupported tag <div>", "unexpected </i>", "<u> is not closed", "a bare < (write &lt;)"),
        HtmlProblems.find("<b><div></i> 1 < 2 <u>"));
    assertEquals(List.of("the message is empty"), HtmlProblems.find("<b> </b>"));
    assertEquals(List.of(), HtmlProblems.find("<span class=\"tg-spoiler\">a</span> &lt;"));
  }

  /**
   * In Turkish the lower case of I is another letter.
   */
  @Test
  void knowsTagsOnTurkishServer() {
    Locale usual = Locale.getDefault();
    Locale.setDefault(Locale.forLanguageTag("tr"));
    try {
      assertEquals(List.of(), HtmlProblems.find("<I>a</I> <STRIKE>b</STRIKE>"));
    } finally {
      Locale.setDefault(usual);
    }
  }
}
