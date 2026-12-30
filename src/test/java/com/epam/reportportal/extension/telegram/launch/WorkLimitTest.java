package com.epam.reportportal.extension.telegram.launch;

import static com.epam.reportportal.extension.telegram.TestSpeed.runQuickly;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.epam.reportportal.extension.telegram.template.MistakeException;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

class WorkLimitTest {

  @Test
  void stopsWorkOfProcessor() {
    runQuickly("endless work", () -> {
      WorkLimit work = new WorkLimit(Duration.ofMillis(50));
      work.check();
      return assertThrows(MistakeException.class, () -> {
        while (true) {
          work.check();
        }
      });
    });
  }

  /**
   * The database may be slow, and that is no fault of a template.
   */
  @Test
  void doesNotCountWaiting() throws InterruptedException {
    WorkLimit work = new WorkLimit(Duration.ofMillis(50));
    Thread.sleep(100);
    work.check();
  }

  @Test
  void doesNotCompareTimesOfDifferentThreads() {
    WorkLimit work = CompletableFuture.supplyAsync(() -> new WorkLimit(Duration.ZERO)).join();
    work.check();
  }
}
