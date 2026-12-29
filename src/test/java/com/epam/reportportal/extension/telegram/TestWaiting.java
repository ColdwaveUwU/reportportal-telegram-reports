package com.epam.reportportal.extension.telegram;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * Waits for the work of other threads.
 */
public final class TestWaiting {

  private static final int LOOKS = 6000;
  private static final int PAUSE = 10;

  private TestWaiting() {
  }

  /**
   * @return false when the condition is not met in a minute
   */
  public static boolean waitFor(BooleanSupplier condition) throws InterruptedException {
    for (int look = 0; look < LOOKS && !condition.getAsBoolean(); look++) {
      Thread.sleep(PAUSE);
    }
    return condition.getAsBoolean();
  }

  /**
   * Waits for a minute at most: with a mistake in the plugin the test must fail and not hang.
   *
   * @return false when the time is over or the thread is interrupted
   */
  public static boolean isOpened(CountDownLatch latch) {
    try {
      return latch.await(1, TimeUnit.MINUTES);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return false;
    }
  }
}
