package com.epam.reportportal.extension.telegram.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.Session;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.UnexpectedRollbackException;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Checks reading in a transaction of ReportPortal. Its session would write the loaded entities back.
 */
class ReadOnlyTransactionTest {

  private boolean isReadOnly;
  private boolean isSpoiled;
  private boolean isAround = true;
  /** The definitions of the requested transactions. */
  private final List<TransactionDefinition> asked = new ArrayList<>();
  private final EntityManagerFactory factory = stub(EntityManagerFactory.class, null);
  private final ReadOnlyTransaction transaction = new ReadOnlyTransaction(new PlatformTransactionManager() {
    @Override
    public TransactionStatus getTransaction(TransactionDefinition definition) {
      asked.add(definition);
      return new SimpleTransactionStatus(!isAround) {
        @Override
        public boolean isRollbackOnly() {
          return isSpoiled || super.isRollbackOnly();
        }
      };
    }

    @Override
    public void commit(TransactionStatus status) {
    }

    @Override
    public void rollback(TransactionStatus status) {
    }
  }, new ReadOnlySession(factory));

  @BeforeEach
  void openSession() {
    Session session = stub(Session.class, null);
    TransactionSynchronizationManager.bindResource(factory, new EntityManagerHolder(stub(EntityManager.class, session)));
  }

  @AfterEach
  void closeSession() {
    TransactionSynchronizationManager.unbindResource(factory);
  }

  @Test
  void readsInTransactionAround() {
    assertEquals("read only: true", transaction.execute(status -> "read only: " + isReadOnly));
    assertEquals(false, isReadOnly, "what ReportPortal reads later is its own business");
    assertEquals(TransactionDefinition.PROPAGATION_REQUIRED, asked.get(0).getPropagationBehavior());

    assertThrows(IllegalStateException.class, () -> transaction.execute(status -> {
      throw new IllegalStateException();
    }));
    assertEquals(false, isReadOnly);

    isReadOnly = true;
    transaction.execute(status -> null);
    assertEquals(true, isReadOnly);
  }

  /**
   * The error must come before the messages are sent.
   */
  @Test
  void failsWhenTransactionAroundIsSpoiled() {
    isSpoiled = true;
    assertThrows(UnexpectedRollbackException.class, () -> transaction.execute(status -> "read"));
    assertEquals(false, isReadOnly);
  }

  /**
   * The session of an own transaction is read-only from the start, and the plugin rolls it back on purpose.
   */
  @Test
  void makesTransactionWhenThereIsNone() {
    isAround = false;
    isSpoiled = true;
    assertEquals("read", transaction.execute(status -> "read"));
    assertEquals(true, asked.get(0).isReadOnly());
  }

  @Test
  void runsWorkOutsideOfTransaction() {
    assertEquals("done", new ReadOnlySession(stub(EntityManagerFactory.class, null)).run(() -> "done"));
    assertEquals(false, isReadOnly);
  }

  private <T> T stub(Class<T> type, Object session) {
    return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, arguments) ->
        switch (method.getName()) {
          case "unwrap" -> session;
          case "isDefaultReadOnly" -> isReadOnly;
          case "setDefaultReadOnly" -> {
            isReadOnly = (boolean) arguments[0];
            yield null;
          }
          case "hashCode" -> System.identityHashCode(proxy);
          case "equals" -> proxy == arguments[0];
          default -> null;
        }));
  }
}
