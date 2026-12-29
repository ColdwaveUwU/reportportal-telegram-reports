package com.epam.reportportal.extension.telegram.sender;

/**
 * Telegram did not accept a message.
 */
public class NotSentException extends Exception {

  private final transient Failure failure;

  public NotSentException(Failure failure) {
    super(failure.reason());
    this.failure = failure;
  }

  public Failure getFailure() {
    return failure;
  }
}
