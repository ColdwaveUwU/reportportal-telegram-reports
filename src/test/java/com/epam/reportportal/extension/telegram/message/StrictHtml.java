package com.epam.reportportal.extension.telegram.message;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Set;

/**
 * Reads a message character by character, as strictly as Telegram does. It shares no code with the plugin on purpose.
 */
final class StrictHtml {

  private static final Set<String> TAGS = Set.of("b", "strong", "i", "em", "u", "ins", "s", "strike", "del", "a", "code",
      "pre", "blockquote", "tg-spoiler", "tg-emoji", "tg-time", "span");

  private final String message;
  private final StringBuilder text;
  private final Deque<String> open = new ArrayDeque<>();

  private StrictHtml(String message, StringBuilder text) {
    this.message = message;
    this.text = text;
  }

  /**
   * @param text receives the text that a user sees
   * @return the reason why Telegram would refuse the message, empty for a good message
   */
  static String read(String message, StringBuilder text) {
    try {
      return new StrictHtml(message, text).read();
    } catch (IllegalStateException e) {
      return e.getMessage();
    }
  }

  private String read() {
    int position = 0;
    while (position < message.length()) {
      position = switch (message.charAt(position)) {
        case '<' -> readTag(position);
        case '&' -> readEntity(position);
        default -> {
          text.append(message.charAt(position));
          yield position + 1;
        }
      };
    }
    if (hasHalfOfLetter()) {
      return "half of a letter";
    }
    if (!open.isEmpty()) {
      return "not closed " + open;
    }
    return text.length() > 4096 ? "long " + text.length() : text.toString().isBlank() ? "empty" : "";
  }

  private int readTag(int start) {
    int end = message.indexOf('>', start);
    if (end < 0) {
      throw new IllegalStateException("tag is not ended");
    }
    String tag = message.substring(start + 1, end);
    String name = tag.replaceAll("^/|[\\s].*", "").toLowerCase();
    if (!TAGS.contains(name)) {
      throw new IllegalStateException("unsupported tag " + tag);
    }
    if (!tag.startsWith("/")) {
      open.push(name);
    } else if (!name.equals(open.poll())) {
      throw new IllegalStateException("unexpected " + tag);
    }
    return end + 1;
  }

  private int readEntity(int start) {
    int end = message.indexOf(';', start);
    String entity = end < 0 ? "" : message.substring(start + 1, end);
    text.append(switch (entity) {
      case "lt" -> "<";
      case "gt" -> ">";
      case "amp" -> "&";
      case "quot" -> "\"";
      default -> {
        if (!entity.matches("#\\d+")) {
          throw new IllegalStateException("broken entity at " + start);
        }
        yield Character.toString(Integer.parseInt(entity.substring(1)));
      }
    });
    return end + 1;
  }

  private boolean hasHalfOfLetter() {
    return text.codePoints().anyMatch(code -> Character.getType(code) == Character.SURROGATE);
  }
}
