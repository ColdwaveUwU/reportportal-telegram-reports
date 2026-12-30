package com.epam.reportportal.extension.telegram.utils;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Gives one limit of time to everything a request does. The timeout of a socket is not enough: it starts again after every
 * received byte, so a slow server could hold a request forever.
 *
 * <p>A request runs in a virtual thread. When such a thread is interrupted, Java closes the socket it waits for, whatever
 * the thread is doing: connecting, writing, reading or closing. A usual thread would wait on. The virtual thread ends with
 * its request, so there is no thread pool to stop together with the plugin.
 */
public final class Deadline {

  /**
   * An action that works with the network.
   */
  public interface Request<T> {

    T make() throws IOException;
  }

  private Deadline() {
  }

  /**
   * @throws SocketTimeoutException when the time is over. The other side may have received the request
   * @throws CancellationException  when the current thread is interrupted: the plugin is stopped
   */
  public static <T> T keep(Duration limit, Request<T> request) throws IOException {
    FutureTask<T> task = new FutureTask<>(request::make);
    Thread.ofVirtual().name("telegram-plugin-request").inheritInheritableThreadLocals(false).start(task);
    try {
      return task.get(limit.toMillis(), TimeUnit.MILLISECONDS);
    } catch (TimeoutException e) {
      throw new SocketTimeoutException("The time is over");
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new CancellationException("The request is broken off");
    } catch (ExecutionException e) {
      throw unwrap(e.getCause());
    } finally {
      task.cancel(true);
    }
  }

  private static IOException unwrap(Throwable cause) {
    if (cause instanceof RuntimeException error) {
      throw error;
    }
    if (cause instanceof Error error) {
      throw error;
    }
    return (IOException) cause;
  }
}
