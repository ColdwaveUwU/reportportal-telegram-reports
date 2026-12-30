package com.epam.reportportal.extension.telegram.event.launch;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/**
 * Finds the finished launches that ReportPortal does not tell plugins about on purpose: those of the debug mode and those
 * that users have merged from others. {@link ReportJournal} must not take them for launches with a lost event.
 *
 * <p>Nothing in the database tells a merged launch from the others. But nobody ever sees it running: it appears finished,
 * and it has begun, as its parts have, long before it appeared.
 */
class UntoldLaunches {

  private static final String LATEST = "SELECT id, start_time, status <> 'IN_PROGRESS' AS is_finished, "
      + ReportJournal.NOW + " AS seen_at FROM launch ORDER BY id DESC LIMIT 2000";
  /**
   * A user may take a launch out of the debug mode later. That is no news about its end.
   */
  private static final String DEBUG = "mode = 'DEBUG' AND status <> 'IN_PROGRESS' AND end_time > " + ReportJournal.NOW
      + " - INTERVAL '30 minutes'";
  /**
   * The row has no owner, so an event about the launch may still take it.
   */
  private static final String LEAVE_OUT = "INSERT INTO telegram_report (launch_id, end_time, owner, is_done) "
      + "SELECT id, end_time, '', TRUE FROM (SELECT id, mode, status, end_time FROM launch ORDER BY id DESC LIMIT 2000) l "
      + "WHERE end_time IS NOT NULL AND (id IN (:merged) OR " + DEBUG + ") ON CONFLICT DO NOTHING";
  /**
   * The start comes from the clock of the client, and it may be a little behind.
   */
  private static final int CLOCK_ERROR_SECONDS = 60;

  private final NamedParameterJdbcTemplate database;
  /**
   * What the last look has seen. It is null before the first one: then nobody knows which launches are new.
   */
  private List<SeenLaunch> known;

  private record SeenLaunch(Long id, LocalDateTime start, boolean isFinished, LocalDateTime seenAt) {

  }

  UntoldLaunches(NamedParameterJdbcTemplate database) {
    this.database = database;
  }

  /**
   * @return the merged launches that have appeared since the last look
   */
  synchronized Set<Long> leaveOut() {
    List<SeenLaunch> latest = database.query(LATEST, (row, index) -> new SeenLaunch(row.getLong("id"),
        row.getObject("start_time", LocalDateTime.class), row.getBoolean("is_finished"),
        row.getObject("seen_at", LocalDateTime.class)));
    Set<Long> merged = known == null || known.isEmpty() ? Set.of() : findMerged(latest);
    /* A list in SQL must not be empty, and no launch has the id 0. */
    database.update(LEAVE_OUT, Map.of("merged", merged.isEmpty() ? Set.of(0L) : merged));
    known = latest;
    return merged;
  }

  /**
   * When launches are deleted, older ones take their places among the latest. They are not new.
   */
  private Set<Long> findMerged(List<SeenLaunch> latest) {
    Set<Long> ids = known.stream().map(SeenLaunch::id).collect(Collectors.toCollection(HashSet::new));
    long oldest = known.getLast().id();
    LocalDateTime before = known.getFirst().seenAt().minusSeconds(CLOCK_ERROR_SECONDS);
    return latest.stream().filter(launch -> launch.isFinished() && launch.id() > oldest && !ids.contains(launch.id())
        && launch.start().isBefore(before)).map(SeenLaunch::id).collect(Collectors.toSet());
  }
}
