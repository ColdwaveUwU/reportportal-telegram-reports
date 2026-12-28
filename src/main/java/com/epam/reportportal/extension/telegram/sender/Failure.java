package com.epam.reportportal.extension.telegram.sender;

import java.time.Duration;

/**
 * Why a message is not sent.
 *
 * @param reason for the user and for the log, without the token of the bot
 * @param pause  how long Telegram asks to wait, zero when it does not say
 */
public record Failure(Kind kind, String reason, Duration pause) {

  public enum Kind {
    /**
     * The same message would fail again, or may have been delivered.
     */
    FINAL,
    /**
     * Telegram has not taken the message now and may take it later.
     */
    TEMPORARY,
    /**
     * Nothing has got to Telegram, and no other message would now.
     */
    UNREACHABLE
  }

  public boolean isWorthRepeating() {
    return kind != Kind.FINAL;
  }
}
