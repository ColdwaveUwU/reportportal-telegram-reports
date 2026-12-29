package com.epam.reportportal.extension.telegram.sender;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.TelegramServer;
import com.epam.reportportal.extension.telegram.TelegramServer.Answer;
import com.epam.reportportal.extension.telegram.sender.Failure.Kind;
import java.io.IOException;
import java.net.NoRouteToHostException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import javax.net.ssl.SSLHandshakeException;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

class TelegramRefusalTest extends TelegramApiFixture {

  /**
   * The status of a refusal is enough. An accepted message is in the chat, even when the answer breaks off.
   */
  @Test
  void takesAnswerThatIsBrokenOffForWhatItsStatusSays() {
    for (String length : List.of("Transfer-Encoding: chunked\r\n\r\n20\r\n{", "Content-Length: 500\r\n\r\n{")) {
      server.answer(new Answer("HTTP/1.1 500 x\r\n" + length, true));
      assertEquals(Kind.TEMPORARY, trySend().orElseThrow().kind(), length);
      server.answer(new Answer("HTTP/1.1 200 x\r\n" + length, true));
      Failure failure = trySend().orElseThrow();
      assertEquals(Kind.FINAL, failure.kind());
      assertTrue(failure.reason().startsWith("Telegram has not answered, the message may be in the chat: "),
          failure.reason());
    }
  }

  /**
   * The received part of a refusal is still useful.
   */
  @Test
  void readsWhatHasComeOfRefusal() {
    server.answer(new Answer("HTTP/1.1 429 x\r\nContent-Length: 500\r\n\r\n{\"parameters\":{\"retry_after\":35}}", true));
    assertEquals(Duration.ofSeconds(35), trySend().orElseThrow().pause());
    server.answer(new Answer("HTTP/1.1 400 x\r\nTransfer-Encoding: chunked\r\n\r\n5\r\nchat \r\n20\r\nnot", true));
    assertTrue(send().orElseThrow().startsWith("Telegram answered 400 chat "), send().orElseThrow());
  }

  @Test
  void takesStatusBeforeWhatTextSays() {
    server.answer(Answer.of(400, "{\"ok\":true}"));
    assertEquals(Optional.of("Telegram answered 400 {\"ok\":true}"), send());
  }

  @Test
  void shortensReason() {
    server.answer(Answer.of(400, "x".repeat(1000)));
    String reason = send().orElseThrow();
    assertEquals(500, reason.length());
    assertTrue(reason.endsWith("x..."), reason);
  }

  @Test
  void namesWhatTelegramRefuses() {
    String answer = "{\"ok\":false,\"description\":\"Bad Request: chat not found\"}";
    for (int refusal : new int[]{400, 401, 403, 404}) {
      server.answer(Answer.of(refusal, answer));
      Failure failure = trySend().orElseThrow();
      assertEquals(Kind.FINAL, failure.kind());
      assertTrue(failure.reason().startsWith("Telegram answered " + refusal), failure.reason());
    }
    server.answer(Answer.of(400, answer));
    assertEquals(Optional.of("Telegram answered 400 " + answer), send());
  }

  /**
   * The HTTP client of Java loses the text of such an answer, another client may keep it.
   */
  @Test
  void saysThatTokenIsWrong() {
    server.answer(Answer.of(401, "{\"description\":\"Unauthorized\"}"));
    assertEquals(new Failure(Kind.FINAL, "Telegram answered 401: the bot token is wrong or revoked", Duration.ZERO),
        trySend().orElseThrow());
    client = new JdkClientHttpRequestFactory();
    assertEquals(Optional.of("Telegram answered 401 {\"description\":\"Unauthorized\"}: the bot token is "
        + "wrong or revoked"), send());
  }

  @Test
  void saysHowLongTelegramAsksToWait() {
    String answer = "{\"ok\":false,\"error_code\":429,\"parameters\":{\"retry_after\":35}}";
    server.answer(Answer.of(429, answer));
    assertEquals(Optional.of(new Failure(Kind.TEMPORARY,
        "Telegram answered 429 " + answer + ": try again in 35 seconds", Duration.ofSeconds(35))), trySend());
    server.answer(Answer.of(429, "Too many"));
    assertEquals(Optional.of(new Failure(Kind.TEMPORARY, "Telegram answered 429 Too many", Duration.ZERO)), trySend());
  }

  @Test
  void asksToWaitOnlyWhenThereAreTooManyMessages() {
    String answer = "{\"parameters\":{\"retry_after\":35}}";
    server.answer(Answer.of(500, answer));
    assertEquals(Optional.of(new Failure(Kind.TEMPORARY, "Telegram answered 500 " + answer, Duration.ZERO)), trySend());
    server.answer(Answer.of(400, answer));
    assertEquals(Optional.of(new Failure(Kind.FINAL, "Telegram answered 400 " + answer, Duration.ZERO)), trySend());
  }

  @Test
  void isWorthRepeatingWhenServerIsBroken() {
    String answer = "<html>Bad Gateway</html>";
    for (int error : new int[]{500, 502, 503}) {
      server.answer(Answer.of(error, answer));
      assertEquals(Optional.of(new Failure(Kind.TEMPORARY, "Telegram answered " + error + " " + answer, Duration.ZERO)),
          trySend());
    }
  }

  /**
   * The proxy has passed the message to Telegram and has not waited for the answer.
   */
  @Test
  void isNotRepeatedWhenProxyHasNotWaited() {
    server.answer(Answer.of(504, "Gateway Timeout"));
    assertEquals(Optional.of(new Failure(Kind.FINAL,
        "Telegram answered 504 Gateway Timeout: the message may be in the chat", Duration.ZERO)), trySend());
  }

  @Test
  void namesNewIdOfGroup() {
    String answer = "{\"ok\":false,\"parameters\":{\"migrate_to_chat_id\":-1001234567890}}";
    server.answer(Answer.of(400, answer));
    assertEquals(Optional.of(new Failure(Kind.FINAL, "Telegram answered 400 " + answer
        + ": the group has a new id, set -1001234567890 in the rule", Duration.ZERO)), trySend());
  }

  @Test
  void isNotRepeatedWhenMessageMayBeInChat() {
    server.answer(TelegramServer.NONE);
    SimpleClientHttpRequestFactory impatient = new SimpleClientHttpRequestFactory();
    impatient.setReadTimeout(Duration.ofMillis(200));
    client = impatient;
    assertEquals(Optional.of(new Failure(Kind.FINAL,
        "Telegram has not answered, the message may be in the chat: SocketTimeoutException", Duration.ZERO)), trySend());
    assertEquals(1, server.getRequests().size());
  }

  /**
   * By default Java repeats a request when the connection closes without an answer.
   */
  @Test
  void isSentOnceWhenConnectionIsClosed() {
    for (Answer answer : List.of(TelegramServer.CLOSED, TelegramServer.BROKEN)) {
      server.getRequests().clear();
      server.answer(answer);
      assertEquals(Kind.FINAL, trySend().orElseThrow().kind());
      assertEquals(1, server.getRequests().size());
    }
  }

  @Test
  void isWorthRepeatingWhenTelegramIsNotReached() throws IOException {
    server.close();
    assertEquals(Optional.of(new Failure(Kind.UNREACHABLE, "Telegram is not reached: ConnectException", Duration.ZERO)),
        trySend());
    for (IOException error : new IOException[]{new SocketTimeoutException("Connect timed out"),
        new UnknownHostException("api.telegram.org"), new NoRouteToHostException("no route"),
        new SSLHandshakeException("terminated"),
        new SocketException("Network is unreachable")}) {
      client = (uri, method) -> {
        throw error;
      };
      assertEquals(Kind.UNREACHABLE, trySend().orElseThrow().kind(), error.toString());
    }
  }

  @Test
  void isNotSentWhenAnotherServerAnswers() {
    server.answer(Answer.of(200, "<html>Sign in</html>"));
    assertEquals(Optional.of("Telegram answered 200 <html>Sign in</html>"), send());
    server.answer(Answer.of(301, ""));
    assertEquals(Optional.of("Telegram answered 301 "), send());
  }

  @Test
  void hidesKeyOfBot() throws IOException {
    server.answer(Answer.of(404, "{\"path\":\"/bot" + KEY + "/sendMessage\"}"));
    assertEquals(Optional.of("Telegram answered 404 {\"path\":\"/bot123456:***/sendMessage\"}"), send());
    assertEquals(Optional.of("Telegram answered 404 {\"path\":\"/bot123456:***/sendMessage\"}"), send(KEY));
    server.answer(Answer.of(404, "/bottoken/"));
    assertEquals(Optional.of("Telegram answered 404 /bot***/"), send("token"));
    server.close();
    assertEquals(Optional.of("Telegram is not reached: ConnectException"), send());
  }
}
