package com.epam.reportportal.extension.telegram;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.time.Duration;

/**
 * PostgreSQL for a test. It is waited for longer than usual: on a computer that is busy with something else it starts slowly.
 */
public final class TestDatabase {

  private TestDatabase() {
  }

  public static EmbeddedPostgres start() throws IOException {
    return EmbeddedPostgres.builder().setPGStartupWait(Duration.ofMinutes(1)).start();
  }
}
