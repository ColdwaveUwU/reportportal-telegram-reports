package com.epam.reportportal.extension.telegram.utils;

import java.util.regex.Pattern;
import org.apache.commons.lang3.StringUtils;

/**
 * Prepares a text from outside for the log: a name a user has given, an answer of a server.
 */
public final class LogText {

  /**
   * Control characters, line separators and the marks that change the direction of a text.
   */
  private static final Pattern UNSAFE = Pattern.compile("[\\p{Cc}\\p{Zl}\\p{Zp}\\u202A-\\u202E\\u2066-\\u2069]");

  /**
   * Longer than any reason of a failure. A name in a request may have any length.
   */
  private static final int LENGTH = 1000;

  private LogText() {
  }

  /**
   * Keeps the text in one line and cuts a long one. Otherwise it could add lines that look like lines of the log.
   *
   * @param text may be null
   */
  public static String toLine(String text) {
    return UNSAFE.matcher(StringUtils.abbreviate(String.valueOf(text), LENGTH)).replaceAll(" ");
  }
}
