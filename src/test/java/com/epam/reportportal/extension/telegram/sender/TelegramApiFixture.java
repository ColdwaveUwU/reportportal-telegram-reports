package com.epam.reportportal.extension.telegram.sender;


import com.epam.reportportal.extension.telegram.TelegramServer;
import com.epam.reportportal.extension.telegram.rule.RuleSettings.Address;
import java.io.IOException;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

/**
 * Sends a message to a local server that stands for Telegram.
 */
abstract class TelegramApiFixture {

  static final String KEY = "123456:secret";

  TelegramServer server;
  ClientHttpRequestFactory client = new SimpleClientHttpRequestFactory();

  @BeforeEach
  void startServer() throws IOException {
    server = new TelegramServer();
  }

  @AfterEach
  void stopServer() throws IOException {
    server.close();
  }

  Optional<String> send() {
    return send(KEY);
  }

  Optional<String> send(String token) {
    return trySend(token).map(Failure::reason);
  }

  Optional<Failure> trySend() {
    return trySend(KEY);
  }

  Optional<Failure> trySend(String token) {
    return trySend(new TelegramApi(client, server.getUrl()), token);
  }

  static Optional<Failure> trySend(TelegramApi telegram, String token) {
    try {
      telegram.sendMessage(new Address("-1", token), "text", Map.of());
      return Optional.empty();
    } catch (NotSentException e) {
      return Optional.of(e.getFailure());
    }
  }
}
