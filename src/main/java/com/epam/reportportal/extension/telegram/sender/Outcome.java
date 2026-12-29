package com.epam.reportportal.extension.telegram.sender;

import java.util.Optional;

/**
 * The result of sending one message.
 *
 * @param failure empty when the message is sent
 */
public record Outcome(TelegramMessage message, Optional<Failure> failure) {

}
