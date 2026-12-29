package com.epam.reportportal.extension.telegram.utils;

import java.sql.Savepoint;
import java.util.function.Supplier;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcOperations;

/**
 * Protects a transaction from an error of one query. After an error PostgreSQL refuses all the queries of a transaction
 * until it is rolled back to a savepoint.
 */
public final class Savepoints {

  private Savepoints() {
  }

  /**
   * @param work uses the same database. When it throws an error, its changes are rolled back and the error is thrown further
   */
  public static <T> T run(JdbcOperations database, Supplier<T> work) {
    return database.execute((ConnectionCallback<T>) connection -> {
      Savepoint beginning = connection.getAutoCommit() ? null : connection.setSavepoint();
      try {
        T result = work.get();
        if (beginning != null) {
          connection.releaseSavepoint(beginning);
        }
        return result;
      } catch (RuntimeException e) {
        if (beginning != null) {
          connection.rollback(beginning);
        }
        throw e;
      }
    });
  }
}
