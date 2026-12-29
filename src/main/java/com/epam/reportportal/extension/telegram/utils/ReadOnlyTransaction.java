package com.epam.reportportal.extension.telegram.utils;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.UnexpectedRollbackException;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A transaction that only reads the entities of ReportPortal, see {@link ReadOnlySession}.
 *
 * <p>A command joins the transaction of ReportPortal. A separate transaction would need a second connection, and many
 * commands at once would block each other. The threads of the plugin have no transaction, so they get a new one.
 */
public class ReadOnlyTransaction implements TransactionOperations {

  private final TransactionTemplate transaction;
  private final ReadOnlySession session;

  public ReadOnlyTransaction(PlatformTransactionManager transactionManager, ReadOnlySession session) {
    this.session = session;
    transaction = new TransactionTemplate(transactionManager);
    transaction.setReadOnly(true);
  }

  /**
   * @throws UnexpectedRollbackException when an earlier error has already spoiled the outer transaction. Without this check
   *                                     the error would come only at the end, after the messages are sent
   */
  @Override
  public <T> T execute(TransactionCallback<T> action) {
    return transaction.execute(status -> status.isNewTransaction() ? action.doInTransaction(status)
        : join(action, status));
  }

  private <T> T join(TransactionCallback<T> action, TransactionStatus status) {
    T result = session.run(() -> action.doInTransaction(status));
    if (status.isRollbackOnly()) {
      throw new UnexpectedRollbackException("The transaction of ReportPortal is rolled back after an error in it");
    }
    return result;
  }
}
