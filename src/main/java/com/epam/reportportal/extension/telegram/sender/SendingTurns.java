package com.epam.reportportal.extension.telegram.sender;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Limits how many commands send at the same time. ReportPortal runs a command in a transaction, so each one holds a
 * connection to the database while Telegram answers. When Telegram is slow, the commands could take all the connections, and
 * ReportPortal would stop. A waiting command holds a connection too, so only a few wait, and not for long: it is enough for
 * a script that sends several reports at once. One project cannot take all the turns and all the places to wait.
 */
class SendingTurns {

  /**
   * How many commands there may be.
   *
   * @param all       of all the projects
   * @param ofProject of one project
   */
  record Limit(int all, int ofProject) {

    private boolean leavesRoom(List<Long> projects, Long projectId) {
      return projects.size() < all && Collections.frequency(projects, projectId) < ofProject;
    }
  }

  private final Limit sending;
  private final Limit present;
  private final Duration patience;
  /**
   * The projects of the commands that send now.
   */
  private final List<Long> senders = new ArrayList<>();
  /**
   * The projects of the commands that send or wait.
   */
  private final List<Long> places = new ArrayList<>();

  /**
   * @param sending  the commands that send
   * @param present  the commands that send or wait
   * @param patience how long a command waits for its turn
   */
  SendingTurns(Limit sending, Limit present, Duration patience) {
    this.sending = sending;
    this.present = present;
    this.patience = patience;
  }

  /**
   * @param refusal gives the result when too many commands are sending
   */
  <T> T take(Long projectId, Supplier<T> work, Supplier<T> refusal) {
    if (!enter(projectId)) {
      return refusal.get();
    }
    try {
      return waitForTurn(projectId) ? send(projectId, work) : refusal.get();
    } finally {
      leave(projectId);
    }
  }

  private <T> T send(Long projectId, Supplier<T> work) {
    try {
      return work.get();
    } finally {
      giveTurnBack(projectId);
    }
  }

  private synchronized boolean enter(Long projectId) {
    return present.leavesRoom(places, projectId) && places.add(projectId);
  }

  private synchronized void leave(Long projectId) {
    places.remove(projectId);
  }

  private synchronized boolean waitForTurn(Long projectId) {
    long end = System.nanoTime() + patience.toNanos();
    try {
      while (!sending.leavesRoom(senders, projectId)) {
        long left = end - System.nanoTime();
        if (left <= 0) {
          return false;
        }
        TimeUnit.NANOSECONDS.timedWait(this, left);
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return false;
    }
    return senders.add(projectId);
  }

  private synchronized void giveTurnBack(Long projectId) {
    senders.remove(projectId);
    notifyAll();
  }

  synchronized boolean isFull() {
    return places.size() == present.all();
  }
}
