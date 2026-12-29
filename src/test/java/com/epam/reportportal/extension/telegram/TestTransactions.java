package com.epam.reportportal.extension.telegram;

import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.UnexpectedRollbackException;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Transactions without a database. It counts the open ones and can imitate errors.
 */
public class TestTransactions implements TransactionOperations {

  private int open;
  private int failures;
  private boolean isFailingAtEnd;
  private boolean isSpoiled;

  public int countOpen() {
    return open;
  }

  /**
   * @param count the number of the next transactions that fail to start, as without a database
   */
  public void failAtStart(int count) {
    failures = count;
    isFailingAtEnd = false;
  }

  /**
   * @param count the number of the next transactions that fail after their work is done
   */
  public void failAtEnd(int count) {
    failures = count;
    isFailingAtEnd = true;
  }

  /**
   * Marks the transaction for rollback, as a repository does after an error. Its commit fails then.
   */
  public void spoil() {
    isSpoiled = true;
  }

  @Override
  public <T> T execute(TransactionCallback<T> action) {
    boolean isFailing = failures-- > 0;
    if (isFailing && !isFailingAtEnd) {
      throw new CannotCreateTransactionException("no database");
    }
    open++;
    try {
      isSpoiled = false;
      SimpleTransactionStatus status = new SimpleTransactionStatus();
      T result = action.doInTransaction(status);
      if (isSpoiled && !status.isRollbackOnly()) {
        throw new UnexpectedRollbackException("an error before");
      }
      if (isFailing) {
        throw new TransactionSystemException("no database");
      }
      return result;
    } finally {
      open--;
    }
  }
}
