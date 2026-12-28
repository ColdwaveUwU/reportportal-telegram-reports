package com.epam.reportportal.extension.telegram.utils;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Knows the HTML a Telegram message may have.
 */
public final class TelegramHtml {

  /**
   * How many characters a message has at most, without the markup.
   */
  public static final int LENGTH_LIMIT = 4096;

  /**
   * How many bytes the Bot API reads at most, with the markup.
   */
  private static final int SIZE_LIMIT = 32_768;
  private static final Set<String> TAGS = Set.of("b", "strong", "i", "em", "u", "ins", "s", "strike", "del", "a", "code",
      "pre", "blockquote", "tg-spoiler", "tg-emoji", "tg-time");
  private static final Pattern SPOILER = Pattern.compile("</span>|<span\\s+class=[\"']?tg-spoiler[\"']?\\s*>",
      Pattern.CASE_INSENSITIVE);
  private static final Pattern TAG = Pattern.compile("<(/?)([a-zA-Z][\\w-]*)[^>]*>");
  private static final Pattern PART = Pattern.compile(TAG + "|&#?\\w+;|.", Pattern.DOTALL);
  private static final Pattern EMPTY_LINK = Pattern.compile("<a\\s+href\\s*=\\s*(?:\"\"|'')\\s*>(.*?)</a>",
      Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
  /**
   * A character written by its number, such as {@code &#123;}.
   */
  private static final Pattern NUMBER = Pattern.compile("&#(?:[xX]([0-9a-fA-F]{1,6})|([0-9]{1,7}));");
  private static final String CUT = "…";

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
    } else if (getSize(message) > SIZE_LIMIT) {
      problems.add("longer than " + SIZE_LIMIT + " bytes with the tags and the links");
    }
    return problems;
  }

  /**
   * Tells whether a message is within both limits of Telegram.
   */
  public static boolean isShortEnough(String message) {
    return getSize(message) <= SIZE_LIMIT && toPlainText(message).length() <= LENGTH_LIMIT;
  }

  private static int getSize(String text) {
    return text.getBytes(StandardCharsets.UTF_8).length;
  }

  /**
   * Leaves out the end of a message that is too long, and closes the tags that are open there.
   *
   * @param after what stands after the message and is not cut, may be empty
   */
  public static String cutEnd(String message, String after) {
    StringBuilder kept = new StringBuilder();
    Deque<String> open = new ArrayDeque<>();
    int length = CUT.length() + toPlainText(after).length();
    int size = getSize(CUT) + getSize(after);
    Matcher part = PART.matcher(message);
    while (part.find()) {
      String text = part.group();
      boolean isTag = part.group(2) != null;
      length += isTag ? 0 : toPlainText(text).length();
      size += getSize(text);
      if (isTag && part.group(1).isEmpty()) {
        size += getSize(close(part.group(2)));
      }
      if (length > LENGTH_LIMIT || size > SIZE_LIMIT) {
        break;
      }
      if (isTag && part.group(1).isEmpty()) {
        open.push(part.group(2));
      } else if (isTag && !open.isEmpty()) {
        size -= getSize(close(open.pop()));
      }
      kept.append(text);
    }
    return kept + CUT + open.stream().map(TelegramHtml::close).collect(Collectors.joining()) + after;
  }

  private static String close(String tag) {
    return "</" + tag + ">";
  }

  /**
   * @return only the tags of a text, one after another
   */
  public static String getTags(String text) {
    return TAG.matcher(text).results().map(MatchResult::group).collect(Collectors.joining());
  }

  /**
   * Leaves the text of a link without an address, which Telegram refuses.
   */
  public static String removeEmptyLinks(String message) {
    return EMPTY_LINK.matcher(message).replaceAll("$1");
  }

  /**
   * Escapes the characters Telegram's HTML reserves; it knows no other named entities.
   */
  public static String escape(String value) {
    return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
  }

  public static String toPlainText(String message) {
    return NUMBER.matcher(TAG.matcher(message).replaceAll("")).replaceAll(TelegramHtml::decode).replace("&lt;", "<")
        .replace("&gt;", ">").replace("&quot;", "\"").replace("&amp;", "&");
  }

  private static String decode(MatchResult number) {
    int code = number.group(1) == null ? Integer.parseInt(number.group(2)) : Integer.parseInt(number.group(1), 16);
    return Matcher.quoteReplacement(Character.isValidCodePoint(code) ? Character.toString(code) : number.group());
  }
}
