package com.epam.reportportal.extension.telegram.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import org.junit.jupiter.api.Test;

class MessageRendererTest {

  private static final Map<String, String> VALUES = Map.of("NAME", "Desktop", "FAILED", "3", "SKIPPED", "0",
      "EMPTY", "", "attribute:branch", "v10.0.5.55", "RAW", "a<b> & \"c\"", "TRICK", "${NAME} $1 \\");

  private static String render(String template) {
    return MessageRenderer.render(template, VALUES, Map.of("LIST", "<a href=\"x\">t</a>"));
  }

  @Test
  void replacesValuesAndKeepsMarkup() {
    assertEquals("<b>Desktop</b> v10.0.5.55: 3", render("<b>${NAME}</b> ${attribute:branch}: ${FAILED}"));
  }

  @Test
  void escapesValues() {
    assertEquals("a&lt;b&gt; &amp; &quot;c&quot;", render("${RAW}"));
  }

  @Test
  void insertsMarkupAsItIs() {
    assertEquals("<a href=\"x\">t</a>", render("${#LIST}${LIST}${/LIST}"));
  }

  @Test
  void doesNotExpandPlaceholdersInsideValues() {
    assertEquals("${NAME} $1 \\", render("${TRICK}"));
  }

  @Test
  void leavesUnknownNameAndClearsMissingAttribute() {
    assertEquals("${TYPO} []", render("${TYPO} [${attribute:none}]"));
  }

  @Test
  void showsSectionOnlyForNonZeroValue() {
    assertEquals("a 3 b", render("a ${#FAILED}${FAILED}${/FAILED}${#SKIPPED}no${/SKIPPED}${#EMPTY}no${/EMPTY} b"));
    assertEquals("", render("${#attribute:none}no${/attribute:none}${#TYPO}no${/TYPO}"));
  }

  @Test
  void leavesNoBlankLinesAfterSections() {
    assertEquals("top\nend", render("top\n${#SKIPPED}skipped: ${SKIPPED}${/SKIPPED}\nend"));
    assertEquals("top\nfailed: 3\nend", render("top\n${#FAILED}\nfailed: ${FAILED}\n${/FAILED}\nend"));
    assertEquals("top\nfailed: 3\nend", render("top\n${#FAILED}failed: ${FAILED}${/FAILED}\nend"));
    assertEquals("top\nend", render("top\n${#SKIPPED}\nskipped\n${/SKIPPED}\nend"));
    assertEquals("a\nend", render("a${#SKIPPED} skipped${/SKIPPED}\nend"));
  }

  @Test
  void resolvesNestedSections() {
    assertEquals("x\n3\ny", render("x\n${#NAME}\n${#SKIPPED}\nno\n${/SKIPPED}\n${#FAILED}\n${FAILED}\n${/FAILED}\n${/NAME}\ny"));
  }

  @Test
  void acceptsWindowsLineBreaks() {
    assertEquals("top\r\nend", render("top\r\n${#SKIPPED}\r\nno\r\n${/SKIPPED}\r\nend"));
  }
}
