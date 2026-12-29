package com.epam.reportportal.extension.telegram.template;

import java.nio.charset.StandardCharsets;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Knows the HTML of Telegram messages: the visible text, the escaping and the limits.
 */
public final class TelegramHtml {

  /**
   * The largest number of visible characters in a message.
   */
  public static final int LENGTH_LIMIT = 4096;

  /**
   * The largest size of a request text in bytes, including the tags.
   */
  public static final int SIZE_LIMIT = 32_768;

  /**
   * A tag. The groups are {@code /} for a closing tag, and the name. The possessive quantifier {@code *+} prevents
   * backtracking: without it a text of long words after a bare {@code <} would take half a minute.
   */
  public static final Pattern TAG = Pattern.compile("<(/?)([a-zA-Z][\\w-]*+)[^>]*+>");

  private static final Pattern EMPTY_LINK = Pattern.compile("<a\\s+href\\s*=\\s*(?:\"\"|'')\\s*>(.*?)</a>",
      Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

  /**
   * A character written as its number, such as {@code &#123;}.
   */
  private static final Pattern NUMBER = Pattern.compile("&#(?:[xX]([0-9a-fA-F]{1,6})|([0-9]{1,7}));");
  private static final int HEXADECIMAL = 16;

  private TelegramHtml() {
  }

  /**
   * Escapes the reserved characters. Telegram knows no other named entities.
   */
  public static String escape(String value) {
    return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
  }

  /**
   * @return the text that a user sees
   */
  public static String toPlainText(String message) {
    return NUMBER.matcher(removeTags(message)).replaceAll(TelegramHtml::decode).replace("&lt;", "<")
        .replace("&gt;", ">").replace("&quot;", "\"").replace("&amp;", "&");
  }

  private static String decode(MatchResult number) {
    int code = number.group(1) == null ? Integer.parseInt(number.group(2))
        : Integer.parseInt(number.group(1), HEXADECIMAL);
    return Matcher.quoteReplacement(Character.isValidCodePoint(code) ? Character.toString(code) : number.group());
  }

  static String removeTags(String message) {
    return matchTags(message).replaceAll("") + message.substring(message.lastIndexOf('>') + 1);
  }

  /**
   * Searches only up to the last {@code >}: no tag can end after it. Otherwise every bare {@code <} would be compared with
   * the whole rest of the text.
   */
  static Matcher matchTags(String text) {
    return TAG.matcher(text.substring(0, text.lastIndexOf('>') + 1));
  }

  /**
   * @return only the tags of the text, joined together
   */
  public static String getTags(String text) {
    return matchTags(text).results().map(MatchResult::group).collect(Collectors.joining());
  }

  /**
   * Replaces the links without an address with their text: Telegram refuses such links.
   */
  static String removeEmptyLinks(String message) {
    return EMPTY_LINK.matcher(message).replaceAll("$1");
  }

  /**
   * Tells whether the message has no visible text. Telegram refuses such a message.
   */
  public static boolean isEmpty(String message) {
    return toPlainText(message).isBlank();
  }

  /**
   * Tells whether the message fits both limits of Telegram.
   */
  public static boolean isShortEnough(String message) {
    return getSize(message) <= SIZE_LIMIT && toPlainText(message).length() <= LENGTH_LIMIT;
  }

  /**
   * @return the size of the text in bytes
   */
  public static int getSize(String text) {
    return text.getBytes(StandardCharsets.UTF_8).length;
  }
}
