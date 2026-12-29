package com.epam.reportportal.extension.telegram.sender;

import java.time.Duration;

/**
 * Why a message is not sent.
 *
 * @param reason text for the user and for the log, without the bot token
 * @param pause  how long Telegram asks to wait, zero when it does not say
 */
public record Failure(Kind kind, String reason, Duration pause) {

  /**
   * Tells what to do after the failure.
   */
  public enum Kind {
    /**
     * Do not retry: the message would fail again, or it may already be in the chat.
     */
    FINAL,
    /**
     * Retry later: Telegram did not accept the message this time.
     */
    TEMPORARY,
    /**
     * Telegram cannot be reached. Retry later, and do not try other messages now.
     */
    UNREACHABLE
  }

  static Failure ofFinal(String reason) {
    return new Failure(Kind.FINAL, reason, Duration.ZERO);
  }

  public boolean isWorthRepeating() {
    return kind != Kind.FINAL;
  }

  /**
   * Tells whether it is useless to send other messages now.
   */
  public boolean stopsOtherMessages() {
    return kind == Kind.UNREACHABLE;
  }
}
