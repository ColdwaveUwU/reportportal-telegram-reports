package com.epam.reportportal.extension.telegram.utils;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Hides a secret in a text of another server. The server may repeat a request in its own way, so the secret may be cut, or
 * some of its characters may be written as codes of an address, of JSON or of HTML.
 */
public final class HiddenText {

  private static final String MARK = "***";
  /**
   * So many characters of a secret in a row are not a coincidence.
   */
  private static final int PART = 8;
  /**
   * One character of the text: {@code %41}, {@code %2541}, <code>&#92;u0041</code>, {@code &#65;}, {@code &#x41;} or itself.
   */
  private static final Pattern SYMBOL = Pattern.compile("%(?:25)*([0-9a-fA-F]{2})|\\\\+u00([0-9a-fA-F]{2})"
      + "|&#[xX]0*([0-9a-fA-F]{1,2});|&#0*(\\d{1,3});|.", Pattern.DOTALL);
  private static final int HEX_GROUPS = 3;
  private static final int HEX = 16;

  private final String text;
  private final String secret;
  /**
   * The text without codes.
   */
  private final StringBuilder plain = new StringBuilder();
  /**
   * Where each character of the plain text starts in the text, and the end of the text.
   */
  private final int[] starts;

  private HiddenText(String text, String secret) {
    this.text = text;
    this.secret = secret;
    this.starts = new int[text.length() + 1];
    Matcher symbols = SYMBOL.matcher(text);
    while (symbols.find()) {
      starts[plain.length()] = symbols.start();
      plain.append(decode(symbols));
    }
    starts[plain.length()] = text.length();
  }

  /**
   * Hides the secret and every part of it from 8 characters on, in small and capital letters. A shorter secret is hidden
   * only as a whole word.
   */
  public static String hide(String text, String secret) {
    return secret.isEmpty() ? text : new HiddenText(text, secret).hide();
  }

  private static char decode(Matcher symbol) {
    for (int group = 1; group <= HEX_GROUPS; group++) {
      if (symbol.group(group) != null) {
        return (char) Integer.parseInt(symbol.group(group), HEX);
      }
    }
    String number = symbol.group(HEX_GROUPS + 1);
    return number == null ? symbol.group().charAt(0) : (char) Integer.parseInt(number);
  }

  private String hide() {
    StringBuilder hidden = new StringBuilder();
    int index = 0;
    while (index < plain.length()) {
      int length = measure(index);
      hidden.append(length > 0 ? MARK : text.substring(starts[index], starts[index + 1]));
      index += Math.max(length, 1);
    }
    return hidden.toString();
  }

  /**
   * @return how many characters from this place on are to be hidden
   */
  private int measure(int index) {
    if (secret.length() < PART) {
      return matchLength(index, 0) == secret.length() && !isInWord(index - 1) && !isInWord(index + secret.length())
          ? secret.length() : 0;
    }
    int longest = 0;
    for (int from = 0; from <= secret.length() - PART; from++) {
      longest = Math.max(longest, matchLength(index, from));
    }
    return longest < PART ? 0 : longest;
  }

  private int matchLength(int index, int from) {
    int length = 0;
    while (from + length < secret.length() && index + length < plain.length()
        && Character.toLowerCase(secret.charAt(from + length)) == Character.toLowerCase(plain.charAt(index + length))) {
      length++;
    }
    return length;
  }

  private boolean isInWord(int index) {
    return index >= 0 && index < plain.length() && Character.isLetterOrDigit(plain.charAt(index));
  }
}
