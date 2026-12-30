package com.epam.reportportal.extension.telegram.event.launch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.event.launch.ReportJournal.MissedLaunch;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/**
 * Checks which launches the plugin takes for ones that nobody reports.
 */
class ReportJournalFindingTest extends JournalFixture {

  private static final String ADDRESS = "https://rp.example/ui/";

  @Test
  void findsLaunchesWithoutEvents() {
    finish(1, 90);
    ReportJournal journal = watchFromHourAgo();
    journal.rememberAddress(1L, ADDRESS + "#other/launches/all/9");
    finish(2, 45);
    finish(3, 3);
    finish(4, 1);
    finish(5, 3);
    finish(6, 3);
    database.update("UPDATE launch SET mode = 'DEBUG' WHERE id = 5");
    database.update("UPDATE launch SET status = 'IN_PROGRESS' WHERE id = 6");
    assertEquals(List.of(new MissedLaunch(3L, 1L, ADDRESS + "#demo/launches/all/3")), journal.look(),
        "2 is no news, the event about 4 may still come, 5 is in the debug mode and 6 is running");
    assertEquals(journal.look(), new ReportJournal(source).look(), "nobody has taken it yet");
    journal.claim(3L);
    assertEquals(List.of(), journal.look());
  }

  /**
   * The first start would report everything that has finished in the last half an hour.
   */
  @Test
  void leavesOutWhatHasFinishedBeforeFirstStart() {
    finish(3, 3);
    ReportJournal journal = new ReportJournal(source);
    assertEquals(List.of(), journal.look());
    assertEquals(List.of(), new ReportJournal(source).look());
    assertTrue(journal.claim(3L).isPresent(), "an event is about a launch that has just finished");
  }

  /**
   * Another version, without this table, may have worked meanwhile and reported everything.
   */
  @Test
  void beginsAnewAfterLongBreak() {
    ReportJournal before = watchFromHourAgo();
    finish(3, 10);
    finish(4, 10);
    before.claim(4L);
    before.release();
    assertEquals(2, new ReportJournal(source).look().size(), "a short break");
    database.update("UPDATE telegram_report SET touched_at = touched_at - INTERVAL '6 minutes' WHERE launch_id = 0");
    assertEquals(List.of(4L), new ReportJournal(source).look().stream().map(MissedLaunch::id).toList(),
        "4 was waiting when the plugin was stopped");
  }

  /**
   * A merged launch appears finished, with the times of its parts.
   */
  @Test
  void leavesOutMergedLaunchesUntilTheirEventsCome() {
    finish(1, 5);
    begin(1, 20);
    finish(2, 5);
    begin(2, 20);
    begin(3, 20);
    ReportJournal journal = watchFromHourAgo();
    journal.claim(2L);
    journal.look();
    database.update("DELETE FROM launch WHERE id = 1");
    finish(3, 3);
    finish(4, 3);
    begin(4, 20);
    finish(5, 3);
    begin(5, 0);
    assertEquals(List.of(3L, 5L), journal.look().stream().map(MissedLaunch::id).toList(),
        "3 was seen running, 5 has begun since the last look, 4 is merged");
    assertEquals(List.of(3L, 5L), new ReportJournal(source).look().stream().map(MissedLaunch::id).toList());
    assertTrue(journal.claim(4L).isPresent(), "not merged after all: ReportPortal tells about it");
    assertEquals(Optional.empty(), journal.claim(4L));
  }

  @Test
  void remembersOnlyAddressOfPage() {
    ReportJournal journal = watchFromHourAgo();
    finish(3, 3);
    assertEquals("", journal.look().getFirst().link());
    journal.rememberAddress(1L, null);
    journal.rememberAddress(1L, "");
    journal.rememberAddress(1L, "https://rp.example/");
    assertEquals("", journal.look().getFirst().link());
    journal.rememberAddress(1L, ADDRESS + "#a/launches/all/1");
    assertEquals(ADDRESS + "#demo/launches/all/3", new ReportJournal(source).look().getFirst().link());
  }

  /**
   * Whoever finishes a launch may name any address in the request, but only for the reports of the own project. The other
   * rows of the table are for the versions before too, and they know nothing about addresses of projects.
   */
  @Test
  void usesAddressOnlyInItsProject() {
    ReportJournal journal = watchFromHourAgo();
    List<Map<String, Object>> before = findRowOfStart();
    finish(3, 3);
    journal.rememberAddress(2L, "https://evil.example/#other/launches/all/1");
    assertEquals("", journal.look().getFirst().link());
    journal.rememberAddress(1L, ADDRESS + "#demo/launches/all/1");
    journal.rememberAddress(2L, "https://worse.example/#other/launches/all/1");
    journal.rememberAddress(1L, "https://" + "x".repeat(2048) + "/#demo/launches/all/1");
    database.update("UPDATE telegram_report SET touched_at = touched_at - INTERVAL '3 days' WHERE launch_id <> 0");
    journal.look();
    journal.release();
    assertEquals(List.of(ADDRESS + "#demo/launches/all/3"),
        new ReportJournal(source).look().stream().map(MissedLaunch::link).toList(), "one row for a launch, not forgotten");
    assertEquals(before, findRowOfStart());
  }

  private static List<Map<String, Object>> findRowOfStart() {
    return database.queryForList("SELECT launch_id, end_time, owner, is_done FROM telegram_report WHERE launch_id = 0");
  }

  /**
   * ReportPortal says nothing about a launch of the debug mode, and a user may take it out of there later.
   */
  @Test
  void leavesOutLaunchesThatFinishedInDebugMode() {
    ReportJournal journal = watchFromHourAgo();
    finish(3, 3);
    database.update("UPDATE launch SET mode = 'DEBUG'");
    assertEquals(List.of(), journal.look());
    database.update("UPDATE launch SET mode = 'DEFAULT'");
    assertEquals(List.of(), journal.look());
  }

  /**
   * An older launch comes into sight when newer ones are deleted, and the clock of a client may be behind.
   */
  @Test
  void doesNotTakeOrdinaryLaunchesForMerged() {
    ReportJournal journal = watchFromHourAgo();
    finish(5, 5);
    begin(5, 20);
    journal.claim(5L);
    journal.look();
    finish(4, 3);
    begin(4, 20);
    finish(6, 3);
    database.update("UPDATE launch SET start_time = now() AT TIME ZONE 'UTC' - INTERVAL '40 seconds' WHERE id = 6");
    assertEquals(List.of(4L, 6L), journal.look().stream().map(MissedLaunch::id).toList());
  }

  /**
   * The database was down for all the servers. The others have had no time to tell that they work.
   */
  @Test
  void takesNothingInTheFirstRoundAfterBreak() {
    finish(3, 10);
    ReportJournal other = watchFromHourAgo();
    AtomicInteger passed = new AtomicInteger();
    ReportJournal journal = new ReportJournal(source) {
      @Override
      LocalDateTime readTime() {
        return super.readTime().plusMinutes(passed.get());
      }
    };
    journal.look();
    other.claim(3L);
    finish(4, 10);
    database.update("UPDATE telegram_report SET touched_at = touched_at - INTERVAL '4 minutes'");
    passed.set(4);
    assertEquals(List.of(), journal.look());
    other.look();
    assertEquals(List.of(4L), journal.look().stream().map(MissedLaunch::id).toList());
  }
}
