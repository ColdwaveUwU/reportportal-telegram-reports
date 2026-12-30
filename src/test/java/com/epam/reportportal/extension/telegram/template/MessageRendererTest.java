package com.epam.reportportal.extension.telegram.template;

import static com.epam.reportportal.extension.telegram.TestSpeed.runQuickly;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class MessageRendererTest {

  private static final Map<String, String> VALUES = Map.of("name", "Desktop", "failed", "3", "skipped", "0",
      "passingRate", "0.0%", "rerun", "false", "attributes.branch", "v10.0.5.55", "attributes.build number", "7",
      "trick", "{name} $1 \\");

  private static final KeyWriter WRITER = new KeyWriter() {
    @Override
    public Optional<Value> find(String key) {
      return Optional.ofNullable(VALUES.getOrDefault(key, key.startsWith("attributes.") ? "" : null)).map(Text::new);
    }

    @Override
    public String write(String key, Value value, String format) {
      return ((Text) value).whole() + (format.isEmpty() ? "" : " as " + format);
    }
  };

  private static String render(String template) {
    return MessageRenderer.render(template, WRITER);
  }

  @Test
  void replacesKeysWithValues() {
    assertEquals("<b>Desktop</b> v10.0.5.55, 7: 3",
        render("<b>{name}</b> { attributes.branch }, {attributes.build number}: {failed?}"));
    assertEquals("Desktop, 3, shown", render("${name}, ${failed?}${#name}, shown${/name}"));
    assertEquals("{name} $1 \\", render("{trick}"));
    assertEquals("3 as 1=a|*=b, 3 as x", render("{failed|1=a|*=b}[, {failed?|x}][, {skipped?|y}]\n{skipped?|z}"));
  }

  @Test
  void leavesOtherBracesAndBracketsAsWritten() {
    String text = "{typo} {typo|x} ${typo?} ${#typo}x{/typo} {/name} {#name} {\"a\": 1} {} [1] [{typo?}] ][ $";
    assertEquals(text, render(text));
    assertEquals("[Desktop] [a [Desktop]]", render("[{name}] [a [{name}]]"));
  }

  @Test
  void leavesOutLineWithNothingToShow() {
    assertEquals("top\nend", render("top\nskipped: {skipped?}\nend"));
    assertEquals("top\nend", render("top\n{rerun?}\nrate {passingRate?}\n{attributes.none?}\nend"));
    assertEquals("top\nfailed: 3\nend", render("top\nfailed: {failed?}\nend"));
    assertEquals("failed 3, skipped 0", render("failed {failed?}, skipped {skipped?}"));
    assertEquals("", render("{skipped?}"));
  }

  @Test
  void leavesOutOnlyBracketsWithNothingToShow() {
    assertEquals("failed 3 in v10.0.5.55",
        render("failed {failed}[, skipped {skipped?}][ in {attributes.branch?}]"));
    assertEquals("a 3.", render("[a {failed?}[ b {skipped?}]]."));
    assertEquals("a 3 ${typo|x}", render("[a {failed?} ${typo?|x}]"));
    assertEquals("<a href=\"x\">[1]</a> 3", render("[<a href=\"x\">[1]</a> {failed?}]"));
    assertEquals("top\nend", render("top\n[{attributes.none?}][ · {rerun?}]\nend"));
  }

  @Test
  void leavesOutSections() {
    assertEquals("a 3 b", render("a {#failed}{failed}{/failed}{#skipped}no{/skipped}{#rerun}no{/rerun} b"));
    assertEquals("top\nfailed\n3\nend", render("top\n{#failed}\nfailed\n{failed}\n{/failed}\nend"));
    assertEquals("top\nend", render("top\n{#skipped}\nno\n{name}\n{/skipped}\nend"));
    assertEquals("x\n3\ny",
        render("x\n{#name}\n{#skipped}\nno\n{/skipped}\n{#failed}\n{failed}\n{/failed}\n{/name}\ny"));
    assertEquals("abc, 1{#failed}2 3{/failed}",
        render("{#name}a{#name}b{/name}c{/name}, {#name}1{#failed}2{/name} 3{/failed}"));
  }

  @Test
  void leavesNoGapInPlaceOfHiddenLines() {
    assertEquals("top\n\nend", render("top\n\n{rerun?}\n{skipped?}\n\nend"));
    assertEquals("top\n\nend", render("top\n\n{#rerun}\ntext\n{/rerun}\n\nend"));
    assertEquals("top\n\nend", render("top\n{rerun?}\n\nend"));
    assertEquals("top\n\nend", render("top\n{attributes.none}\n{rerun?}\n\nend"));
    assertEquals("top", render("{rerun?}\n\ntop"));
    assertEquals("top\n\n\nend", render("top\n\n\nend"));
  }

  @Test
  void acceptsWindowsLineBreaks() {
    assertEquals("top\r\nend", render("top\r\n{#rerun}\r\nno\r\n{/rerun}\r\n{rerun?}\r\nend"));
  }

  @Test
  void findsWhatStaysUnresolved() {
    assertEquals(List.of("${typo:x}", "{oops?}", "{#name}", "{/failed}"), MessageRenderer.findUnresolved(
        "${typo:x} ${typo:x} {#skipped}{oops?}{/skipped} {#name} {/failed} {trick}", WRITER));
    assertEquals(List.of("{passing rate}", "${имя}", "{a,b}", "${1}"), MessageRenderer.findUnresolved(
        "{passing rate} ${имя} {a,b} ${1} {\"a\": 1} {} {1}", WRITER));
    assertEquals(List.of(), MessageRenderer.findUnresolved("$${name}{\"a\": 1}", WRITER), "a sum in dollars");
  }

  /**
   * The last line before the gap is filled once and not for every blank line. A deep nest of brackets is searched too.
   */
  @Test
  void readsLongTemplateAtOnce() {
    AtomicInteger written = new AtomicInteger();
    KeyWriter counting = new KeyWriter() {
      @Override
      public Optional<Value> find(String key) {
        return WRITER.find(key);
      }

      @Override
      public String write(String key, Value value, String format) {
        written.incrementAndGet();
        return "";
      }
    };
    assertEquals("{name}\nend", MessageRenderer.resolve("{name}\n{skipped?}" + "\n".repeat(5_000) + "end", counting));
    assertEquals(1, written.get());

    String nest = "[".repeat(50_000) + "{name?}" + "]".repeat(50_000);
    String shown = "[".repeat(49_999) + "Desktop" + "]".repeat(49_999);
    assertEquals(shown, runQuickly("a nest of brackets", () -> render(nest)));
  }

  @Test
  void stopsWritingEndlessMessage() {
    KeyWriter huge = new KeyWriter() {
      @Override
      public Optional<Value> find(String key) {
        return Optional.of(new Text("x"));
      }

      @Override
      public String write(String key, Value value, String format) {
        return "x".repeat(100_000);
      }
    };
    assertEquals(300_001, MessageRenderer.fill("{a}{a}{a}!", huge).length(), "much more than Telegram takes, but whole");
    String beginning = MessageRenderer.fill("{a}".repeat(5_000), huge);
    assertEquals(400_000, beginning.length());
    assertTrue(MessageRenderer.isOverfull(beginning));
  }
}
