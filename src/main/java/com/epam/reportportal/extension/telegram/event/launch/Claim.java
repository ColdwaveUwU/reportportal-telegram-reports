package com.epam.reportportal.extension.telegram.event.launch;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;

/**
 * One end of a launch that this plugin has to report, see {@link ReportJournal}.
 */
class Claim {

  private final Long launchId;
  private final LocalDateTime end;
  private final Set<Long> expected = new HashSet<>();
  private final Set<Long> queued;
  private final Set<Long> reported;

  /**
   * @param end      null when the end is not written in the table
   * @param reported the ids of the rules that need nothing more, maybe thanks to another plugin before this one
   */
  Claim(Long launchId, LocalDateTime end, Set<Long> reported) {
    this.launchId = launchId;
    this.end = end;
    this.reported = new HashSet<>(reported);
    this.queued = new HashSet<>(reported);
  }

  Long getLaunchId() {
    return launchId;
  }

  LocalDateTime getEnd() {
    return end;
  }

  /**
   * @param rules the rules that are to report this end
   */
  synchronized void expect(Set<Long> rules) {
    expected.addAll(rules);
  }

  /**
   * The message of the rule is to wait for Telegram, so the rule must not be planned again.
   *
   * @return false when the rule has a message there already
   */
  synchronized boolean queue(Long rule) {
    return queued.add(rule);
  }

  /**
   * The rules need nothing more: Telegram has got their messages, or there is nothing to send.
   */
  synchronized void report(Set<Long> rules) {
    queued.addAll(rules);
    reported.addAll(rules);
  }

  synchronized Set<Long> getQueued() {
    return Set.copyOf(queued);
  }

  synchronized Set<Long> getReported() {
    return Set.copyOf(reported);
  }

  synchronized boolean isDone() {
    return reported.containsAll(expected);
  }
}
