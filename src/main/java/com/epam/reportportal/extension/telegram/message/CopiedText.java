package com.epam.reportportal.extension.telegram.message;

import com.epam.reportportal.extension.telegram.template.KeyWriter;
import com.epam.reportportal.extension.telegram.template.MessageRenderer;
import com.epam.reportportal.extension.telegram.template.TelegramHtml;
import com.epam.reportportal.extension.telegram.template.Value;
import java.util.Optional;

/**
 * Writes the text for copying at the end of a message. The text is formatted as code, because Telegram copies code by a tap.
 */
final class CopiedText {

  /**
   * The way to write a brace in a template when it does not open a key.
   */
  private static final String BRACE = "&#123;";
  private static final int LONGEST = TelegramHtml.LENGTH_LIMIT / 2;

  /**
   * Writes the values without HTML tags.
   */
  private record PlainText(KeyWriter values) implements KeyWriter {

    @Override
    public Optional<Value> find(String key) {
      return values.find(key);
    }

    @Override
    public String write(String key, Value value, String format) {
      return TelegramHtml.toPlainText(values.write(key, value, format));
    }
  }

  private CopiedText() {
  }

  /**
   * Escapes the text: a value may contain something that looks like a tag or a key.
   *
   * @return Telegram HTML to add to the message; empty when there is nothing to copy or the text is too long
   */
  static String write(String template, KeyWriter values, Notes notes) {
    String filled = MessageRenderer.render(template, new PlainText(values));
    String text = filled.replace(BRACE, "{").strip();
    if (MessageRenderer.isOverfull(filled) || text.length() > LONGEST) {
      notes.add("The text to copy is too long for Telegram and is left out");
      return "";
    }
    return text.isEmpty() ? "" : "\n\n<code>" + TelegramHtml.escape(text).replace("{", BRACE) + "</code>";
  }
}
