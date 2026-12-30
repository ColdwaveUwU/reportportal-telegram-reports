package com.epam.reportportal.extension.telegram.utils;

import java.sql.SQLException;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.hibernate.exception.JDBCConnectionException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.RecoverableDataAccessException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.transaction.TransactionException;

/**
 * Tells temporary errors of the database from permanent ones, such as a wrong query. Only a temporary error is worth a
 * retry.
 */
public final class DatabaseErrors {

  private DatabaseErrors() {
  }

  /**
   * Spring has classes for most of the temporary errors, but not for the errors in the middle of a transaction.
   */
  public static boolean mayPass(Throwable error) {
    return error instanceof TransientDataAccessException || error instanceof RecoverableDataAccessException
        || error instanceof DataAccessResourceFailureException || error instanceof TransactionException
        || ExceptionUtils.getThrowableList(error).stream().anyMatch(DatabaseErrors::isOfServer);
  }

  /**
   * Checks the classes of PostgreSQL error codes: 08 - connection, 53 - resources, 57P - shutdown, 58 - system. The code
   * 25006 means that the server is read-only, as while another one takes its place. An error without a code does not come
   * from the database itself, so it is about the connection. When the connection is lost, Hibernate cannot commit or roll
   * back and throws its own error.
   */
  private static boolean isOfServer(Throwable cause) {
    if (cause instanceof SQLException sql) {
      return StringUtils.isEmpty(sql.getSQLState())
          || StringUtils.startsWithAny(sql.getSQLState(), "08", "53", "57P", "58", "25006");
    }
    return cause instanceof JDBCConnectionException || cause instanceof org.hibernate.TransactionException;
  }
}
