package com.epam.reportportal.extension.telegram.utils;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Knows the HTML a Telegram message may have.
 */
public final class TelegramHtml {

  private static final int LENGTH_LIMIT = 4096;
  private static final Set<String> TAGS = Set.of("b", "strong", "i", "em", "u", "ins", "s", "strike", "del", "a", "code",
      "pre", "blockquote", "tg-spoiler", "tg-emoji", "tg-time");
  private static final Pattern SPOILER = Pattern.compile("</span>|<span\\s+class=[\"']?tg-spoiler[\"']?\\s*>",
      Pattern.CASE_INSENSITIVE);
  private static final Pattern TAG = Pattern.compile("<(/?)([a-zA-Z][\\w-]*)[^>]*>");

  private TelegramHtml() {
  }

  /**
   * Names what Telegram would refuse: an unknown tag, a tag not closed in order, no text or a text over the limit.
   */
  public static List<String> findProblems(String message) {
    List<String> problems = new ArrayList<>();
    Deque<String> open = new ArrayDeque<>();
    Matcher tag = TAG.matcher(message);
    while (tag.find()) {
      String name = tag.group(2).toLowerCase();
      if (!TAGS.contains(name) && !SPOILER.matcher(tag.group()).matches()) {
        problems.add("unsupported tag " + tag.group());
      } else if (tag.group(1).isEmpty()) {
        open.push(name);
      } else if (!name.equals(open.poll())) {
        problems.add("unexpected " + tag.group());
      }
    }
    open.forEach(name -> problems.add("<" + name + "> is not closed"));
    if (TAG.matcher(message).replaceAll("").contains("<")) {
      problems.add("a bare < (write &lt;)");
    }
    String text = toPlainText(message);
    if (text.isBlank()) {
      problems.add("the message is empty");
    } else if (text.length() > LENGTH_LIMIT) {
      problems.add("longer than " + LENGTH_LIMIT + " characters");
    }
    return problems;
  }

  /**
   * Escapes the characters Telegram's HTML reserves; it knows no other named entities.
   */
  public static String escape(String value) {
    return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
  }

  public static String toPlainText(String message) {
    return TAG.matcher(message).replaceAll("").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
        .replace("&amp;", "&");
  }
}
