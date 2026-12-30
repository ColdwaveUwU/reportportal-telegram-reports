package com.epam.reportportal.extension.telegram.template;

/**
 * A mistake in a template or a condition. The message explains it to the author. Any other exception means an error in the
 * plugin itself.
 */
public class MistakeException extends IllegalArgumentException {

  private static final long serialVersionUID = 1L;
  private static final int LONGEST_QUOTE = 100;

  public MistakeException(String message) {
    super(message);
  }

  /**
   * @return the text in quotes, only its beginning when it is long: the explanation goes to the page and to the log
   */
  public static String quote(String text) {
    if (text.length() <= LONGEST_QUOTE) {
      return "\"" + text + "\"";
    }
    int end = Character.isHighSurrogate(text.charAt(LONGEST_QUOTE - 1)) ? LONGEST_QUOTE - 1 : LONGEST_QUOTE;
    return "\"" + text.substring(0, end) + "…\"";
  }
}
