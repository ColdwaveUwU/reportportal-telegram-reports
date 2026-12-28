package com.epam.reportportal.extension.telegram;

import java.time.Duration;
import java.util.Comparator;
import java.util.PriorityQueue;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Runs the tasks in the thread of the test and by a time of its own, which goes only when the test tells it to.
 */
public class ManualExecutor extends ScheduledThreadPoolExecutor {

  private final PriorityQueue<Task> tasks = new PriorityQueue<>(
      Comparator.comparingLong(Task::time).thenComparingLong(Task::number));
  private long now;
  private long count;

  public ManualExecutor() {
    super(0);
  }

  public long getTime() {
    return now;
  }

  /**
   * Runs what is to be run by now.
   */
  public void run() {
    advance(Duration.ZERO);
  }

  public void advance(Duration duration) {
    long end = now + duration.toNanos();
    while (!tasks.isEmpty() && tasks.peek().time() <= end) {
      Task task = tasks.remove();
      now = task.time();
      task.action().run();
    }
    now = end;
  }

  @Override
  public void execute(Runnable action) {
    schedule(action, 0, TimeUnit.NANOSECONDS);
  }

  @Override
  public ScheduledFuture<?> schedule(Runnable action, long delay, TimeUnit unit) {
    tasks.add(new Task(now + unit.toNanos(delay), count++, action));
    return null;
  }

  private record Task(long time, long number, Runnable action) {

  }
}
