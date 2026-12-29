package com.epam.reportportal.extension.telegram.template;

import static com.epam.reportportal.extension.telegram.TestSpeed.runQuickly;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class TelegramHtmlTest {

  /**
   * A word after a bare {@code <} looks like a tag up to the end of the text.
   */
  @Test
  void readsLongWordsAtOnce() {
    for (String text : List.of("<" + "a".repeat(200_000), "<aaaaaaaaa".repeat(20_000))) {
      assertEquals(text, runQuickly(text.substring(0, 20), () -> TelegramHtml.toPlainText(text)));
    }
  }

  @Test
  void readsTextAsTelegramShowsIt() {
    assertEquals("a < b & \"c\" {x}", TelegramHtml.toPlainText("<b>a</b> &lt; b &amp; &quot;c&quot; &#123;x&#x7D;"));
    assertEquals("😀$1", TelegramHtml.toPlainText("&#128512;&#x24;1"));
    assertEquals("&#123; &#9999999; &nbsp;", TelegramHtml.toPlainText("&amp;#123; &#9999999; &nbsp;"));
  }
}
