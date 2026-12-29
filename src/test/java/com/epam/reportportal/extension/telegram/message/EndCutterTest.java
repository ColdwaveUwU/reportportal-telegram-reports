package com.epam.reportportal.extension.telegram.message;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.template.HtmlProblems;
import com.epam.reportportal.extension.telegram.template.TelegramHtml;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

class EndCutterTest {

  /**
   * Most of the bytes here are tags, and the open tags must still be closed.
   */
  @Test
  void takesAllTheRoomThereIs() {
    Set<Integer> sizes = new TreeSet<>();
    for (String message : List.of("<blockquote>x</blockquote>".repeat(4000), "<blockquote>x".repeat(4000))) {
      for (int more = 0; more < 26; more++) {
        String cut = EndCutter.cut("x".repeat(more) + message, "");
        sizes.add(TelegramHtml.getSize(cut));
        assertEquals(List.of(), HtmlProblems.find(cut));
      }
    }
    assertEquals(32_768, Collections.max(sizes), "the whole limit is used, and no more");
    assertTrue(Collections.min(sizes) > 32_768 - 30, sizes.toString());
  }

  @Test
  void keepsWhatStandsAfterLongText() {
    String after = "\n\n<code>" + "&#123;".repeat(1000) + "</code>";
    String message = EndCutter.cut("<b>" + "a".repeat(5000) + "</b>", after);
    assertEquals("<b>" + "a".repeat(4096 - 1 - 1002) + "…</b>" + after, message);
  }
}
