package com.epam.reportportal.extension.telegram.event.launch;

import com.epam.reportportal.extension.telegram.analysis.StoppedLaunches;
import com.epam.reportportal.extension.telegram.utils.DatabaseErrors;
import com.epam.reportportal.extension.telegram.utils.Repeats;
import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Reads finished launches in the threads of the plugin. When the database fails, the task retries the reading later, see
 * {@link Repeats}. The result is used once, and only when the launch has not finished again meanwhile.
 *
 * <p>Known limit: a rerun launch may get two messages after a failure of the database. The retry may already read the new
 * end of the launch, and the event about this end comes later or to another server. With several servers the same happens
 * without a failure, when the database is slow: the first server reads the launch only after its second end. The event of
 * ReportPortal does not say which end it is about.
 */
public class LaunchTasks {

  private static final Logger LOGGER = LoggerFactory.getLogger(LaunchTasks.class);

  private final ScheduledExecutorService executor;
  private final LongSupplier time;
  private final StoppedLaunches stopped;
  private final Map<Long, Tasks> launches = new HashMap<>();
  private boolean isClosed;

  /**
   * The unfinished tasks of one launch, one task for each wait of its rules. The state is shared, so the log has one line
   * about a launch and not one for every task.
   */
  private static class Tasks {

    private final Set<Task> unfinished = new HashSet<>();
    private boolean isWarned;
    private final Set<String> reasons = new HashSet<>();
  }

  private static class Task {

    private final Long launchId;
    private final Supplier<Runnable> reading;
    private final long added;
    private int attempts;

    /**
     * @param reading returns the action to run with the result
     */
    private Task(Long launchId, Supplier<Runnable> reading, long added) {
      this.launchId = launchId;
      this.reading = reading;
      this.added = added;
    }
  }

  /**
   * @param time gives nanoseconds, like {@link System#nanoTime()}
   */
  public LaunchTasks(ScheduledExecutorService executor, LongSupplier time, StoppedLaunches stopped) {
    this.executor = executor;
    this.time = time;
    this.stopped = stopped;
  }

  /**
   * Replaces all the tasks of the launch with a new one: after a rerun the launch finishes again.
   */
  public synchronized <T> void restart(Long launchId, Supplier<T> reading, Consumer<T> use) {
    launches.remove(launchId);
    add(launchId, reading, use);
  }

  /**
   * @param reading only reads the database, so a retry is safe
   * @param use     gets the result once. It must be quick, because it blocks the tasks of other launches
   */
  public synchronized <T> void add(Long launchId, Supplier<T> reading, Consumer<T> use) {
    if (isClosed) {
      stopped.name(launchId);
      return;
    }
    Task task = new Task(launchId, () -> {
      T result = reading.get();
      return () -> use.accept(result);
    }, time.getAsLong());
    launches.computeIfAbsent(launchId, id -> new Tasks()).unfinished.add(task);
    schedule(task, Duration.ZERO);
  }

  /**
   * Gives up all the tasks and names their launches in the log. Call it before the thread pool stops.
   */
  public synchronized void close() {
    isClosed = true;
    launches.keySet().forEach(stopped::name);
    launches.clear();
  }

  private void schedule(Task task, Duration pause) {
    executor.schedule(() -> run(task), pause.toMillis(), TimeUnit.MILLISECONDS);
  }

  private void run(Task task) {
    if (!isUnfinished(task)) {
      return;
    }
    Runnable use;
    try {
      use = task.reading.get();
    } catch (RuntimeException | Error e) {
      fail(task, e);
      return;
    }
    finish(task, use);
  }

  /**
   * @return false when the launch has finished again or the plugin is stopped
   */
  private synchronized boolean isUnfinished(Task task) {
    return launches.containsKey(task.launchId) && launches.get(task.launchId).unfinished.contains(task);
  }

  /**
   * Uses the result under the lock. So a new end of the launch comes either before this, and the result is dropped, or after
   * it.
   */
  private synchronized void finish(Task task, Runnable use) {
    if (!isUnfinished(task)) {
      return;
    }
    try {
      use.run();
    } catch (RuntimeException | Error e) {
      giveUp(task, "Failed to process Telegram notification for launch {}", e);
    }
    remove(task);
  }

  private synchronized void fail(Task task, Throwable error) {
    if (!isUnfinished(task)) {
      return;
    }
    if (!DatabaseErrors.mayPass(error)) {
      giveUp(task, "Failed to process Telegram notification for launch {}", error);
      remove(task);
      return;
    }
    task.attempts++;
    Optional<Duration> pause = Repeats.findPause(task.attempts, Duration.ofNanos(time.getAsLong() - task.added));
    if (pause.isEmpty()) {
      giveUp(task, "The messages of launch {} are not sent: the database has been failing for too long", error);
      remove(task);
      return;
    }
    warn(task, error);
    schedule(task, pause.get());
  }

  private void warn(Task task, Throwable error) {
    Tasks tasks = launches.get(task.launchId);
    if (!tasks.isWarned) {
      LOGGER.warn("The database has failed, the messages of launch {} are to be sent later", task.launchId, error);
      tasks.isWarned = true;
      /*
       * The warning resets the known reasons. The last line about a launch in the log must say what really happened, so an
       * earlier reason may be written again.
       */
      tasks.reasons.clear();
    }
  }

  private void giveUp(Task task, String reason, Throwable error) {
    if (launches.get(task.launchId).reasons.add(reason + error.getClass())) {
      LOGGER.error(reason, task.launchId, error);
    }
  }

  private void remove(Task task) {
    Tasks tasks = launches.get(task.launchId);
    tasks.unfinished.remove(task);
    if (tasks.unfinished.isEmpty()) {
      launches.remove(task.launchId);
    }
  }
}
