package com.epam.reportportal.extension.telegram.utils;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.util.function.Supplier;
import org.hibernate.Session;
import org.springframework.orm.jpa.EntityManagerFactoryUtils;

/**
 * Keeps Hibernate from writing back the entities that the plugin only reads. Hibernate considers every loaded rule changed.
 * At the end of the transaction it would write the rule back and undo the changes that users have made meanwhile.
 *
 * <p>The loaded entities stay read-only until the end of the transaction. This is safe, because ReportPortal changes nothing
 * after a command.
 *
 * <p>For the same reason the plugin must not change a loaded entity: the change would not get to the database, and no error
 * would tell about it. The plugin saves its own data by SQL, see {@code SavedSecrets} and {@code SentMessages}.
 */
public class ReadOnlySession {

  private final EntityManagerFactory entityManagerFactory;

  public ReadOnlySession(EntityManagerFactory entityManagerFactory) {
    this.entityManagerFactory = entityManagerFactory;
  }

  /**
   * @param work runs without protection when there is no transaction, because nothing is written back then
   */
  public <T> T run(Supplier<T> work) {
    EntityManager current = EntityManagerFactoryUtils.getTransactionalEntityManager(entityManagerFactory);
    return current == null ? work.get() : run(current.unwrap(Session.class), work);
  }

  private static <T> T run(Session session, Supplier<T> work) {
    boolean isReadOnly = session.isDefaultReadOnly();
    session.setDefaultReadOnly(true);
    try {
      return work.get();
    } finally {
      session.setDefaultReadOnly(isReadOnly);
    }
  }
}
