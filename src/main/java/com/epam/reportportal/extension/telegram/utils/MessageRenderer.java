package com.epam.reportportal.extension.telegram.utils;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fills a message template: {@code ${NAME}} becomes the value, {@code ${#NAME}...${/NAME}} stays only when the value is
 * neither empty nor zero. An unknown name is left as written, so that a typo is seen in the message.
 */
public final class MessageRenderer {

  public static final String ATTRIBUTE_PREFIX = "attribute:";

  private static final Pattern SECTION = Pattern.compile(
      "(?s)\\$\\{#([^}]+)}(\\R?)(.*?)\\$\\{/\\1}(\\R?)");
  private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{([^}#/][^}]*)}");

  private MessageRenderer() {
  }

  /**
   * @param values texts, escaped when inserted
   * @param markup ready Telegram HTML, inserted as it is
   */
  public static String render(String template, Map<String, String> values, Map<String, String> markup) {
    Map<String, String> all = new HashMap<>(values);
    all.putAll(markup);
    return PLACEHOLDER.matcher(resolveSections(template, all)).replaceAll(match -> {
      String name = match.group(1);
      return Matcher.quoteReplacement(
          markup.containsKey(name) ? markup.get(name) : resolveValue(match.group(), name, values));
    });
  }

  /**
   * Keeps or drops the sections. A tag that has a line to itself, and a line left empty by a dropped section, leave no
   * blank line behind.
   */
  private static String resolveSections(String template, Map<String, String> values) {
    StringBuilder result = new StringBuilder();
    Matcher section = SECTION.matcher(template);
    int position = 0;
    while (section.find()) {
      result.append(template, position, section.start());
      boolean startsLine = section.start() == 0 || template.charAt(section.start() - 1) == '\n';
      String lineBreak = section.group(4);
      if (isShown(values.get(section.group(1)))) {
        String body = resolveSections(section.group(3), values);
        boolean tagOnOwnLine = startsLine && !section.group(2).isEmpty();
        result.append(tagOnOwnLine ? "" : section.group(2)).append(body);
        result.append(tagOnOwnLine && (body.isEmpty() || body.endsWith("\n")) ? "" : lineBreak);
      } else if (!startsLine) {
        result.append(lineBreak);
      }
      position = section.end();
    }
    return result.append(template.substring(position)).toString();
  }

  private static boolean isShown(String value) {
    return value != null && !value.isBlank() && !"0".equals(value);
  }

  private static String resolveValue(String placeholder, String name, Map<String, String> values) {
    if (values.containsKey(name)) {
      return escape(values.get(name));
    }
    return name.startsWith(ATTRIBUTE_PREFIX) ? "" : placeholder;
  }

  /**
   * Escapes the characters Telegram's HTML reserves; it knows no other named entities.
   */
  public static String escape(String value) {
    return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
  }
}
