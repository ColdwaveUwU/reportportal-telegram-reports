package com.epam.reportportal.extension.telegram.sender;

import com.epam.reportportal.extension.telegram.rule.BotToken;
import com.epam.reportportal.extension.telegram.sender.Failure.Kind;
import com.epam.reportportal.extension.telegram.utils.HiddenText;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.time.Duration;
import javax.net.ssl.SSLHandshakeException;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatusCode;

/**
 * Explains to people why a message is not sent, and to the queue whether to try again.
 */
final class ApiFailures {

  private static final int REASON_LENGTH = 500;
  /**
   * Enough to have a whole reason after the key is hidden in it.
   */
  private static final int READ_LENGTH = 20 * REASON_LENGTH;
  private static final int UNAUTHORIZED = 401;
  private static final int TOO_MANY_REQUESTS = 429;
  private static final int GATEWAY_TIMEOUT = 504;

  private ApiFailures() {
  }

  /**
   * A successful answer may break off before {@code "ok"} is read. Then the message may already be in the chat, so the
   * failure is about the connection.
   */
  static Failure explain(ApiAnswer answer, String token) {
    HttpStatusCode status = answer.status();
    if (status.is2xxSuccessful() && answer.end().isPresent()) {
      return explain(answer.end().get());
    }
    JsonNode json = answer.readJson();
    /* Telegram explains a refusal in words. Another server may answer with anything, so its answer is told as it is. */
    String text = StringUtils.defaultIfBlank(json.path("description").textValue(), answer.text());
    String reason = StringUtils.abbreviate("Telegram answered " + status.value() + " " + hideKey(text, token),
        REASON_LENGTH);
    JsonNode parameters = json.path("parameters");
    long newChat = parameters.path("migrate_to_chat_id").asLong();
    if (newChat != 0) {
      return Failure.ofFinal(reason + ": the group has a new id, set " + newChat + " in the rule");
    }
    return switch (status.value()) {
      case UNAUTHORIZED -> Failure.ofFinal(reason.strip() + ": the bot token is wrong or revoked");
      /* A proxy returns 504 when Telegram did not answer in time. */
      case GATEWAY_TIMEOUT -> Failure.ofFinal(reason.strip() + ": the message may be in the chat");
      case TOO_MANY_REQUESTS -> explainPause(reason, Math.max(0, parameters.path("retry_after").asLong()));
      default -> status.is5xxServerError() ? new Failure(Kind.TEMPORARY, reason, Duration.ZERO) : Failure.ofFinal(reason);
    };
  }

  private static Failure explainPause(String reason, long seconds) {
    boolean isTold = seconds == 0 || reason.endsWith("retry after " + seconds);
    return new Failure(Kind.TEMPORARY, isTold ? reason : reason + ": try again in " + seconds + " seconds",
        Duration.ofSeconds(seconds));
  }

  /**
   * Hides the key of the bot in the text of an answer: a server other than Telegram may repeat the address of the request.
   * A piece right after the id of the bot is hidden too, even if it is short.
   */
  private static String hideKey(String answer, String token) {
    return HiddenText.hide(StringUtils.truncate(answer, READ_LENGTH), BotToken.getKey(token))
        .replaceAll("(?i)(?<![0-9])(" + BotToken.getId(token) + "(?::|%3A))[\\w%-]+", "$1***");
  }

  /**
   * Only an error before the request is sent allows a retry. After any other error the message may already be in the chat.
   * The text of the error is not used, because it may contain the address with the token.
   */
  static Failure explain(IOException error) {
    String name = error.getClass().getSimpleName();
    return isBeforeRequest(error) ? new Failure(Kind.UNREACHABLE, "Telegram is not reached: " + name, Duration.ZERO)
        : Failure.ofFinal("Telegram has not answered, the message may be in the chat: " + name);
  }

  private static boolean isBeforeRequest(IOException error) {
    return error instanceof ConnectException || error instanceof NoRouteToHostException
        || error instanceof UnknownHostException || error instanceof SSLHandshakeException
        || error instanceof SocketTimeoutException && StringUtils.containsIgnoreCase(error.getMessage(), "connect")
        || error instanceof SocketException && StringUtils.containsIgnoreCase(error.getMessage(), "unreachable");
  }
}
