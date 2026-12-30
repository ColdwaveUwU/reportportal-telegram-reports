package com.epam.reportportal.extension.telegram.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class DeadlineTest {

  private static final Duration LONG = Duration.ofMinutes(1);

  @Test
  void givesResultOrErrorOfRequest() throws IOException {
    assertEquals("done", Deadline.keep(LONG, () -> "done"));
    for (Throwable error : new Throwable[]{new IOException(), new IllegalStateException(), new NoClassDefFoundError()}) {
      assertSame(error, assertThrows(error.getClass(), () -> Deadline.keep(LONG, () -> {
        if (error instanceof IOException broken) {
          throw broken;
        }
        if (error instanceof Error missing) {
          throw missing;
        }
        throw (RuntimeException) error;
      })));
    }
  }

  @Test
  void closesSocketWhenTimeIsOver() throws Exception {
    try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
        Socket client = new Socket(server.getInetAddress(), server.getLocalPort()); Socket accepted = server.accept()) {
      CountDownLatch end = new CountDownLatch(1);
      assertThrows(SocketTimeoutException.class, () -> Deadline.keep(Duration.ofMillis(100), () -> {
        try {
          return client.getInputStream().read();
        } finally {
          end.countDown();
        }
      }));
      assertTrue(end.await(10, TimeUnit.SECONDS), "the thread of the request ends");
      assertEquals(-1, assertTimeoutPreemptively(Duration.ofSeconds(10), () -> accepted.getInputStream().read()));
    }
  }

  @Test
  void breaksOffWhenPluginIsStopped() {
    Thread.currentThread().interrupt();
    CountDownLatch never = new CountDownLatch(1);
    assertThrows(CancellationException.class, () -> Deadline.keep(LONG, () -> {
      try {
        return never.await(1, TimeUnit.MINUTES);
      } catch (InterruptedException e) {
        throw new IOException(e);
      }
    }));
    assertTrue(Thread.interrupted(), "the thread of the plugin knows it too");
  }
}
