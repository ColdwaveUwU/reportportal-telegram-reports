package com.epam.reportportal.extension.telegram.utils;

import java.util.concurrent.atomic.AtomicReference;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Runs an action as a part of the current transaction. An error rolls back only this part. Without a current transaction the
 * action gets its own.
 *
 * <p>PROPAGATION_NESTED of Spring would do the same, but it does not work with Hibernate.
 */
public class PartialTransaction implements TransactionOperations {

  private final TransactionTemplate transaction;
  private final JdbcTemplate database;

  public PartialTransaction(PlatformTransactionManager transactionManager, DataSource dataSource) {
    this.transaction = new TransactionTemplate(transactionManager);
    this.database = new JdbcTemplate(dataSource);
  }

  /**
   * Throws the error after the template has finished. An error inside the template would make Spring roll back the whole
   * transaction.
   */
  @Override
  public <T> T execute(TransactionCallback<T> action) {
    AtomicReference<RuntimeException> error = new AtomicReference<>();
    T result = transaction.execute(status -> {
      try {
        return Savepoints.run(database, () -> action.doInTransaction(status));
      } catch (RuntimeException e) {
        error.set(e);
        return null;
      }
    });
    if (error.get() != null) {
      throw error.get();
    }
    return result;
  }
}
