package com.epam.reportportal.extension.telegram.sender;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.TestWaiting;
import com.epam.reportportal.extension.telegram.sender.Failure.Kind;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A server in place of Telegram that answers without an end. The answer must take neither the memory nor the threads of
 * ReportPortal.
 */
class TelegramLimitsTest {

  private static final String KEY = "123456:secret";
  private static final int MEGABYTE = 1 << 20;
  private static final String BAD = "HTTP/1.1 400 x\r\n";
  private static final String GOOD = "HTTP/1.1 200 x\r\n";
  private static final String UNCERTAIN = "Telegram has not answered, the message may be in the chat: ";
  private static final Duration SHORT = Duration.ofMillis(300);

  private final AtomicLong sent = new AtomicLong();
  private final CountDownLatch isClosed = new CountDownLatch(1);
  private final Set<Integer> clients = ConcurrentHashMap.newKeySet();
  private ServerSocket server;
  private String scheme = "http";

  @BeforeEach
  void open() throws IOException {
    server = new ServerSocket(0, 5, InetAddress.getLoopbackAddress());
  }

  @AfterEach
  void close() throws IOException {
    server.close();
  }

  /**
   * Sends the head, and then the part again and again until the client closes the connection.
   */
  private void answer(String head, String part, long pause) {
    Thread thread = new Thread(() -> {
      try (Socket connection = server.accept()) {
        assertTrue(connection.getInputStream().read(new byte[MEGABYTE]) > 0);
        OutputStream output = connection.getOutputStream();
        output.write(head.getBytes(StandardCharsets.US_ASCII));
        byte[] bytes = part.getBytes(StandardCharsets.US_ASCII);
        while (sent.addAndGet(bytes.length) < 1L << 32) {
          output.write(bytes);
          output.flush();
          Thread.sleep(pause);
        }
      } catch (IOException | InterruptedException e) {
        isClosed.countDown();
      }
    });
    thread.setDaemon(true);
    thread.start();
  }

  private Optional<Failure> send(Duration limit) {
    TelegramApi telegram = new TelegramApi(JavaClient::new, scheme + "://127.0.0.1:" + server.getLocalPort(), limit);
    return assertTimeoutPreemptively(Duration.ofSeconds(20), () -> TelegramApiFixture.trySend(telegram, KEY));
  }

  private void assertCut(Kind kind, String reason) {
    Failure failure = send(Duration.ofMinutes(1)).orElseThrow();
    assertEquals(kind, failure.kind());
    assertTrue(failure.reason().startsWith(reason), failure.reason());
    assertClosedSoon();
  }

  private void assertClosedSoon() {
    assertTrue(TestWaiting.isOpened(isClosed), "the connection is closed");
    assertTrue(sent.get() < 32L * MEGABYTE, "the server has sent " + sent);
  }

  @Test
  void readsOnlyBeginningOfRefusalWithoutEnd() {
    answer(BAD + "\r\n", "x".repeat(MEGABYTE), 0);
    assertCut(Kind.FINAL, "Telegram answered 400 xxx");
  }

  @Test
  void readsOnlyBeginningOfRefusalWithItsLength() {
    answer("HTTP/1.1 502 x\r\nContent-Length: 4294967296\r\n\r\n", "x".repeat(MEGABYTE), 0);
    assertCut(Kind.TEMPORARY, "Telegram answered 502 xxx");
  }

  @Test
  void messageMayBeInChatWhenLongAnswerDoesNotSay() {
    answer(GOOD + "Transfer-Encoding: chunked\r\n\r\n", "100000\r\n" + "x".repeat(MEGABYTE) + "\r\n", 0);
    assertCut(Kind.FINAL, UNCERTAIN + "TooLongAnswerException");
  }

  @Test
  void takesLongAnswerThatBeginsWithOk() {
    answer(GOOD + "\r\n{\"ok\":true,\"result\":{\"text\":\"", "x".repeat(MEGABYTE), 0);
    assertEquals(Optional.empty(), send(Duration.ofMinutes(1)));
    assertClosedSoon();
  }

  /**
   * Every part comes in time for the timeout of the socket.
   */
  @Test
  void doesNotWaitForSlowAnswerLongerThanItsTime() {
    answer(GOOD + "\r\n", "x", 50);
    assertOutOfTime();
  }

  @Test
  void doesNotWaitForSlowHeadersLongerThanTheirTime() {
    answer(GOOD + "X-Slow: ", "x", 50);
    assertOutOfTime();
  }

  /**
   * Java reads such a line in one call that does not return.
   */
  @Test
  void doesNotWaitForSlowLengthOfChunk() {
    answer(GOOD + "Transfer-Encoding: chunked\r\n\r\n", "0", 50);
    assertOutOfTime();
  }

  /**
   * The beginning of an encrypted connection: the answer to the greeting comes byte by byte.
   */
  @Test
  void doesNotWaitForSlowEncryption() {
    scheme = "https";
    answer("\u0016\u0003\u0003\u0040\u0000", "x", 50);
    assertOutOfTime();
  }

  private void assertOutOfTime() {
    assertEquals(Optional.of(Failure.ofFinal(UNCERTAIN + "SocketTimeoutException")), send(SHORT));
    assertClosedSoon();
  }

  /**
   * A new connection for each message would cost time, above all the encryption of it.
   */
  @Test
  void keepsConnectionForNextMessage() {
    Thread thread = new Thread(() -> {
      while (!server.isClosed()) {
        try (Socket connection = server.accept()) {
          clients.add(connection.getPort());
          serve(connection);
        } catch (IOException e) {
          isClosed.countDown();
        }
      }
    });
    thread.setDaemon(true);
    thread.start();
    for (int number = 0; number < 5; number++) {
      assertEquals(Optional.empty(), send(Duration.ofMinutes(1)));
    }
    assertEquals(1, clients.size());
  }

  /**
   * The request is sent in chunks, and the last one is empty.
   */
  private static void serve(Socket connection) throws IOException {
    InputStream input = connection.getInputStream();
    byte[] end = "\r\n0\r\n\r\n".getBytes(StandardCharsets.US_ASCII);
    byte[] last = new byte[end.length];
    for (int symbol = input.read(); symbol >= 0; symbol = input.read()) {
      System.arraycopy(last, 1, last, 0, last.length - 1);
      last[last.length - 1] = (byte) symbol;
      if (Arrays.equals(last, end)) {
        String answer = GOOD + "Content-Length: 11\r\n\r\n{\"ok\":true}";
        connection.getOutputStream().write(answer.getBytes(StandardCharsets.UTF_8));
      }
    }
  }
}
