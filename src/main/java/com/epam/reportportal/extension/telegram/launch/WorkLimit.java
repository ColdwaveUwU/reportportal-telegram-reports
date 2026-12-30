package com.epam.reportportal.extension.telegram.launch;

import com.epam.reportportal.extension.telegram.template.MistakeException;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.time.Duration;

/**
 * Stops a template or a condition that keeps the processor busy: any user may try one, and a rule with one would hold up the
 * reports of all the projects. An ordinary message takes some milliseconds. This is the time of the processor and not of the
 * clock, so a slow database or a busy server does not stop anything.
 */
final class WorkLimit {

  private static final Duration LIMIT = Duration.ofSeconds(5);
  private static final ThreadMXBean THREADS = ManagementFactory.getThreadMXBean();

  private final Thread thread = Thread.currentThread();
  private final long end;

  WorkLimit() {
    this(LIMIT);
  }

  WorkLimit(Duration limit) {
    this.end = readTime() + limit.toNanos();
  }

  /**
   * Every thread has a time of its own, so the work is measured only in the thread that has begun it.
   *
   * @throws MistakeException when the work has taken too long
   */
  void check() {
    if (Thread.currentThread() == thread && readTime() > end) {
      throw new MistakeException("the template and the condition take too much time: make them simpler");
    }
  }

  /**
   * @return -1 when Java cannot tell the time; then nothing is stopped
   */
  private static long readTime() {
    return THREADS.isCurrentThreadCpuTimeSupported() && THREADS.isThreadCpuTimeEnabled() ? THREADS.getCurrentThreadCpuTime()
        : -1;
  }
}
