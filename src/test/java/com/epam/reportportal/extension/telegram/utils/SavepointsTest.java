package com.epam.reportportal.extension.telegram.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.Savepoint;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

class SavepointsTest {

  private final List<String> calls = new ArrayList<>();
  private boolean isAutoCommit;

  /**
   * Otherwise the database keeps every savepoint until the end of the transaction.
   */
  @Test
  void savepointIsReleasedAfterWork() {
    assertEquals("done", run(() -> "done"));
    assertEquals(List.of("setSavepoint", "releaseSavepoint"), calls);
  }

  @Test
  void workIsTakenBackAfterError() {
    assertThrows(IllegalStateException.class, () -> run(() -> {
      throw new IllegalStateException();
    }));
    assertEquals(List.of("setSavepoint", "rollback"), calls);
  }

  @Test
  void thereIsNoSavepointWithoutTransaction() {
    isAutoCommit = true;
    assertEquals("done", run(() -> "done"));
    assertEquals(List.of(), calls);
  }

  private String run(Supplier<String> work) {
    Connection connection = (Connection) Proxy.newProxyInstance(getClass().getClassLoader(),
        new Class<?>[]{Connection.class}, (proxy, method, arguments) -> switch (method.getName()) {
          case "getAutoCommit" -> isAutoCommit;
          case "isClosed" -> false;
          case "setSavepoint" -> {
            calls.add(method.getName());
            yield Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{Savepoint.class},
                (savepoint, asked, none) -> null);
          }
          case "rollback", "releaseSavepoint" -> {
            calls.add(method.getName());
            yield null;
          }
          default -> null;
        });
    return Savepoints.run(new JdbcTemplate(new SingleConnectionDataSource(connection, true)), work);
  }
}
