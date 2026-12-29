package com.epam.reportportal.extension.telegram.template;

/**
 * A mistake in a template or a condition. The message explains it to the author. Any other exception means an error in the
 * plugin itself.
 */
public class MistakeException extends IllegalArgumentException {

  private static final long serialVersionUID = 1L;

  public MistakeException(String message) {
    super(message);
  }
}
