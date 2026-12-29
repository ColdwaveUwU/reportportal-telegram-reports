package com.epam.reportportal.extension.telegram.utils;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.SQLException;
import java.util.List;
import org.hibernate.exception.GenericJDBCException;
import org.hibernate.exception.JDBCConnectionException;
import org.hibernate.exception.SQLGrammarException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.dao.InvalidDataAccessApiUsageException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.dao.RecoverableDataAccessException;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.orm.jpa.JpaSystemException;
import org.springframework.transaction.CannotCreateTransactionException;

class DatabaseErrorsTest {

  @Test
  void tellsErrorsThatMayPassFromThoseThatStay() {
    for (Throwable error : List.of(new QueryTimeoutException(""), new PessimisticLockingFailureException(""),
        new RecoverableDataAccessException(""), new DataAccessResourceFailureException(""),
        new CannotCreateTransactionException(""), new JDBCConnectionException("", null),
        fromHibernate(new SQLException("terminating connection", "57P01")),
        fromHibernate(new SQLException("the connection is broken", "08006")),
        fromHibernate(new SQLException("too many connections", "53300")),
        fromHibernate(new SQLException("the disk is broken", "58030")),
        fromHibernate(new SQLException("Connection is closed")),
        new JpaSystemException(new org.hibernate.TransactionException("Unable to rollback")))) {
      assertTrue(DatabaseErrors.mayPass(error), error.toString());
    }
    for (Throwable error : List.of(new BadSqlGrammarException("", "SELECT", new SQLException("no such column", "42703")),
        new InvalidDataAccessApiUsageException(""), new EmptyResultDataAccessException(1),
        new SQLGrammarException("", new SQLException("no such column", "42703")),
        fromHibernate(new SQLException("the transaction is aborted", "25P02")),
        fromHibernate(new SQLException("canceled by the user", "57014")),
        fromHibernate(new SQLException("the statement is too complex", "54001")),
        fromHibernate(new SQLException("the table is in use", "55006")), new IllegalStateException(),
        new NoClassDefFoundError())) {
      assertFalse(DatabaseErrors.mayPass(error), error.toString());
    }
  }

  /**
   * Wraps an error as a repository does when Spring has no class for it.
   */
  private static JpaSystemException fromHibernate(SQLException error) {
    return new JpaSystemException(new GenericJDBCException("could not extract ResultSet", error));
  }
}
