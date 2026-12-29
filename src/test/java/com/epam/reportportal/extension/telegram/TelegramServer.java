package com.epam.reportportal.extension.telegram;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.function.Function;

/**
 * A local server that stands for Telegram. It keeps connections open, as Telegram does, and can break them off.
 */
public class TelegramServer implements AutoCloseable {

  public static final Answer ACCEPTED = Answer.of(200, "{\"ok\":true,\"result\":{\"message_id\":1}}");
  /** Closes the connection without an answer. */
  public static final Answer CLOSED = new Answer("", true);
  /** Closes the connection in the middle of the answer. */
  public static final Answer BROKEN = new Answer("HTTP/1.1 200 OK\r\nContent-Length: 500\r\n\r\n{\"ok\":", true);
  /** Gives no answer until the server is closed. */
  public static final Answer NONE = new Answer("", false);

  private final List<Request> requests = new CopyOnWriteArrayList<>();
  private final CountDownLatch end = new CountDownLatch(1);
  private final ServerSocket server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
  private final List<Socket> connections = new CopyOnWriteArrayList<>();
  private volatile Throwable failure;
  private volatile Function<Request, Answer> answers = request -> ACCEPTED;

  /**
   * @param text   the raw text of the answer
   * @param isLast whether the server closes the connection after it
   */
  public record Answer(String text, boolean isLast) {

    public static Answer of(int status, String body) {
      return new Answer("HTTP/1.1 " + status + " x\r\nLocation: /elsewhere\r\nContent-Type: application/json\r\n"
          + "Content-Length: " + body.getBytes(StandardCharsets.UTF_8).length + "\r\n\r\n" + body, false);
    }

    public Answer andClose() {
      return new Answer(text, true);
    }
  }

  /**
   * @param headers by their names in lower case
   */
  public record Request(String method, String path, Map<String, String> headers, String body) {

    public JsonNode read() throws IOException {
      return new ObjectMapper().readTree(body);
    }
  }

  public TelegramServer() throws IOException {
    start(this::accept);
  }

  public String getUrl() {
    return "http://127.0.0.1:" + server.getLocalPort() + "/";
  }

  /**
   * @return the received requests in their order
   */
  public List<Request> getRequests() {
    return requests;
  }

  public void answer(Answer answer) {
    answers = request -> answer;
  }

  public void answer(Function<Request, Answer> chosen) {
    answers = chosen;
  }

  /**
   * @throws AssertionError when the code of the server has failed: otherwise the test would see only a broken connection
   */
  @Override
  public void close() throws IOException {
    end.countDown();
    server.close();
    for (Socket connection : connections) {
      connection.close();
    }
    if (failure != null) {
      throw new AssertionError("The server in place of Telegram has failed", failure);
    }
  }

  private void accept() {
    while (!server.isClosed()) {
      try {
        Socket connection = server.accept();
        connections.add(connection);
        start(() -> serve(connection));
      } catch (IOException e) {
        if (!server.isClosed()) {
          throw new UncheckedIOException(e);
        }
      }
    }
  }

  private void serve(Socket connection) {
    try (connection) {
      answer(connection);
    } catch (IOException e) {
      /* The client or the end of the test has closed the connection. */
    }
  }

  private void answer(Socket connection) throws IOException {
    InputStream input = new BufferedInputStream(connection.getInputStream());
    for (Request request = read(input); request != null; request = read(input)) {
      requests.add(request);
      Answer answer = choose(request);
      if (answer == NONE) {
        waitForEnd();
      }
      connection.getOutputStream().write(answer.text().getBytes(StandardCharsets.UTF_8));
      if (answer.isLast()) {
        return;
      }
    }
  }

  /**
   * Keeps the failure before the connection closes, so that the test cannot end without it.
   */
  private Answer choose(Request request) {
    try {
      return answers.apply(request);
    } catch (RuntimeException | Error e) {
      failure = e;
      return CLOSED;
    }
  }

  private void waitForEnd() {
    try {
      end.await();
    } catch (InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }

  /**
   * @return null when the client has closed the connection
   */
  private static Request read(InputStream input) throws IOException {
    String start = readLine(input);
    if (start.isEmpty()) {
      return null;
    }
    Map<String, String> headers = new TreeMap<>();
    for (String header = readLine(input); !header.isEmpty(); header = readLine(input)) {
      String[] parts = header.split(":", 2);
      headers.put(parts[0].toLowerCase(Locale.ROOT), parts[1].strip());
    }
    String length = headers.get("content-length");
    return new Request(start.split(" ")[0], start.split(" ")[1], headers, length == null ? readChunks(input)
        : new String(input.readNBytes(Integer.parseInt(length)), StandardCharsets.UTF_8));
  }

  private static String readChunks(InputStream input) throws IOException {
    ByteArrayOutputStream body = new ByteArrayOutputStream();
    for (int size = readSize(input); size > 0; size = readSize(input)) {
      body.write(input.readNBytes(size));
      readLine(input);
    }
    readLine(input);
    return body.toString(StandardCharsets.UTF_8);
  }

  private static int readSize(InputStream input) throws IOException {
    return Integer.parseInt(readLine(input), 16);
  }

  private static String readLine(InputStream input) throws IOException {
    StringBuilder line = new StringBuilder();
    for (int symbol = input.read(); symbol >= 0 && symbol != '\n'; symbol = input.read()) {
      line.append((char) symbol);
    }
    return line.toString().strip();
  }

  private void start(Runnable action) {
    Thread thread = new Thread(action, "telegram-server");
    thread.setDaemon(true);
    thread.setUncaughtExceptionHandler((failed, error) -> failure = error);
    thread.start();
  }
}
