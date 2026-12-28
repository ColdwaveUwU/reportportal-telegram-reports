package com.epam.reportportal.extension.telegram.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class TelegramHtmlTest {

  @Test
  void readsTextAsTelegramShowsIt() {
    assertEquals("a < b & \"c\" {x}", TelegramHtml.toPlainText("<b>a</b> &lt; b &amp; &quot;c&quot; &#123;x&#x7D;"));
    assertEquals("😀$1", TelegramHtml.toPlainText("&#128512;&#x24;1"));
    assertEquals("&#123; &#9999999; &nbsp;", TelegramHtml.toPlainText("&amp;#123; &#9999999; &nbsp;"));
  }

  @Test
  void keepsWhatStandsAfterLongText() {
    String after = "\n\n<code>" + "&#123;".repeat(1000) + "</code>";
    String message = TelegramHtml.cutEnd("<b>" + "a".repeat(5000) + "</b>", after);
    assertEquals("<b>" + "a".repeat(4096 - 1 - 1002) + "…</b>" + after, message);
  }
}
