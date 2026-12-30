package com.epam.reportportal.extension.telegram.event.launch;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.epam.reportportal.extension.telegram.TestLog;
import com.epam.reportportal.extension.telegram.TestWaiting;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class LaunchWatchTest {

  /**
   * After an uncaught error the executor would never run it again.
   */
  @Test
  void goesOnAfterAnyErrorAndLogsItOnce() throws InterruptedException {
    AtomicInteger looks = new AtomicInteger();
    ReportJournal journal = new ReportJournal(new DriverManagerDataSource()) {
      @Override
      List<MissedLaunch> look() {
        looks.incrementAndGet();
        throw new NoClassDefFoundError("any");
      }
    };
    ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor();
    try (TestLog log = new TestLog(LaunchWatch.class)) {
      LaunchWatch watch = new LaunchWatch(journal, new TelegramLaunchFinishEventListener(null, null, null, null, journal));
      watch.start(executor, Duration.ofMillis(5));
      Assertions.assertTrue(TestWaiting.waitFor(() -> looks.get() > 3));
      watch.stop();
      assertEquals(List.of("Finished launches are not looked for"), log.getMessages());
    } finally {
      executor.shutdownNow();
    }
  }
}
