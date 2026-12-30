package com.epam.reportportal.extension.telegram.event.launch;

import com.epam.reportportal.extension.telegram.utils.DatabaseErrors;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/**
 * Remembers which ends of launches the plugin reports, in a small table of its own. ReportPortal tells plugins about a
 * finished launch, but it drops this event when many launches finish together. With the table the plugin finds such launches
 * itself, and only one plugin on all the servers reports an end. What a stopped plugin has not sent is taken again.
 *
 * <p>All the times are in UTC, as ReportPortal writes them: the servers may have different time zones.
 */
public class ReportJournal {

  static final String NOW = "(now() AT TIME ZONE 'UTC')";

  private static final Logger LOGGER = LoggerFactory.getLogger(ReportJournal.class);

  /**
   * A working plugin touches its rows every round of {@link LaunchWatch}. A row that is not touched for so long is left by
   * a plugin that has been stopped.
   */
  private static final String IS_LEFT = "NOT r.is_done AND r.touched_at < " + NOW + " - INTERVAL '3 minutes'";
  private static final String CLAIM = "INSERT INTO telegram_report AS r (launch_id, end_time, owner) "
      + "SELECT id, end_time, :owner FROM launch WHERE id = :launch AND status <> 'IN_PROGRESS' AND end_time IS NOT NULL "
      + "ON CONFLICT (launch_id, end_time) DO UPDATE SET owner = EXCLUDED.owner, is_done = FALSE, touched_at = " + NOW
      + " WHERE " + IS_LEFT + " OR r.owner = '' OR :again AND r.owner = :owner AND NOT r.is_done"
      + " RETURNING end_time, reported_rules";
  private static final String OF_CLAIM = " WHERE launch_id = :launch AND end_time = :end AND owner = :owner";
  private static final String KEEP = "UPDATE telegram_report SET touched_at = " + NOW + OF_CLAIM
      + " AND touched_at > '-infinity'";
  private static final String IS_LAST_END = "SELECT EXISTS (SELECT 1 FROM launch WHERE id = :launch AND end_time = :end "
      + "AND status <> 'IN_PROGRESS')";
  private static final String MARK = "UPDATE telegram_report SET reported_rules = :rules, is_done = :done" + OF_CLAIM;
  /**
   * The row of a deleted launch is never done, so it is left alone after a day.
   */
  private static final String TOUCH = "UPDATE telegram_report SET touched_at = " + NOW + " WHERE launch_id = 0 "
      + "OR owner = :owner AND NOT is_done AND touched_at > '-infinity' AND end_time > " + NOW + " - INTERVAL '1 day'";
  private static final String RELEASE = "UPDATE telegram_report SET touched_at = '-infinity' "
      + "WHERE owner = :owner AND NOT is_done";
  private static final String SAVE_ADDRESS = "UPDATE telegram_report SET owner = :address "
      + "WHERE launch_id = 0 AND owner <> :address";
  /**
   * The event has two minutes to come first. After half an hour a report is no news. Looks only at the latest launches: the
   * table of launches has no index by time.
   */
  private static final String FIND = "SELECT l.id, l.project_id, p.name, since.owner AS address "
      + "FROM (SELECT id, project_id, status, mode, end_time FROM launch ORDER BY id DESC LIMIT 10000) l "
      + "JOIN project p ON p.id = l.project_id JOIN telegram_report since ON since.launch_id = 0 "
      + "LEFT JOIN telegram_report r ON r.launch_id = l.id AND r.end_time = l.end_time "
      + "WHERE l.status <> 'IN_PROGRESS' AND l.mode = 'DEFAULT' "
      + "AND l.end_time BETWEEN " + NOW + " - INTERVAL '30 minutes' AND " + NOW + " - INTERVAL '2 minutes' "
      + "AND (r.launch_id IS NULL AND l.end_time > since.end_time OR " + IS_LEFT + ") ORDER BY l.id";
  private static final String FORGET = "DELETE FROM telegram_report WHERE launch_id <> 0 "
      + "AND end_time < " + NOW + " - INTERVAL '1 day' AND touched_at < " + NOW + " - INTERVAL '1 day'";

  /**
   * Longer than the pause between two looks, shorter than the time after which a row is left.
   */
  private static final Duration BREAK = Duration.ofSeconds(90);

  private final NamedParameterJdbcTemplate database;
  private final ReportTable table;
  private final UntoldLaunches untold;
  /**
   * The name of this plugin among the plugins of all the servers and of all the starts.
   */
  private final String owner = UUID.randomUUID().toString();
  /**
   * The claims whose marks the database has not taken yet.
   */
  private final Set<Claim> unsaved = ConcurrentHashMap.newKeySet();
  /**
   * The launches whose claim has failed. The database may have written it before the connection broke.
   */
  private final Set<Long> unclear = ConcurrentHashMap.newKeySet();
  /**
   * When the last look was, by the clock of the database.
   */
  private LocalDateTime lastLook;
  private String address = "";

  /**
   * A finished launch that nobody reports.
   *
   * @param link the address of its page, empty when the plugin does not know the address of ReportPortal yet
   */
  record MissedLaunch(Long id, Long projectId, String link) {

  }

  public ReportJournal(DataSource dataSource) {
    database = new NamedParameterJdbcTemplate(dataSource);
    table = new ReportTable(database);
    untold = new UntoldLaunches(database);
  }

  /**
   * Takes the last end of a launch. When the table cannot be used, the plugin reports by the events of ReportPortal alone,
   * as if there were no other plugins.
   *
   * @return empty when this end is taken already, or the launch is running again
   * @throws RuntimeException when the database is down for a moment, see {@link DatabaseErrors}
   */
  Optional<Claim> claim(Long launchId) {
    try {
      if (table.prepare()) {
        return take(launchId);
      }
    } catch (RuntimeException e) {
      if (DatabaseErrors.mayPass(e)) {
        unclear.add(launchId);
        throw e;
      }
      table.warnOnce(e);
    }
    return Optional.of(new Claim(launchId, null, Set.of()));
  }

  private Optional<Claim> take(Long launchId) {
    List<Claim> claims = database.query(CLAIM,
        Map.of("launch", launchId, "owner", owner, "again", unclear.contains(launchId)), (row, index) -> new Claim(launchId,
            row.getObject("end_time", LocalDateTime.class), readIds(row.getString("reported_rules"))));
    unclear.remove(launchId);
    return claims.stream().findFirst();
  }

  /**
   * Call it before the messages are sent. While the database was down, another server may have taken the launch.
   *
   * @return whether this plugin still has to report this end
   */
  boolean keep(Claim claim) {
    return claim.getEnd() == null || database.update(KEEP, describe(claim)) > 0;
  }

  /**
   * @return false when the launch has been run again or deleted since
   */
  boolean isLastEnd(Claim claim) {
    return claim.getEnd() != null
        && Boolean.TRUE.equals(database.queryForObject(IS_LAST_END, describe(claim), Boolean.class));
  }

  /**
   * Writes down that these rules need nothing more. The end is done when no expected rule is left. When the database fails,
   * the next look writes it.
   */
  void mark(Claim claim, Set<Long> rules) {
    claim.report(rules);
    if (claim.getEnd() != null) {
      save(claim);
    }
  }

  /**
   * Holds the claim, so that an older mark does not take the place of a newer one.
   */
  private void save(Claim claim) {
    synchronized (claim) {
      try {
        Map<String, Object> marks = new HashMap<>(describe(claim));
        marks.put("rules", StringUtils.join(claim.getReported(), ","));
        marks.put("done", claim.isDone());
        database.update(MARK, marks);
        unsaved.remove(claim);
      } catch (RuntimeException e) {
        unsaved.add(claim);
        LOGGER.warn("It is not written down yet that launch {} is reported", claim.getLaunchId(), e);
      }
    }
  }

  private Map<String, Object> describe(Claim claim) {
    return Map.of("launch", claim.getLaunchId(), "end", claim.getEnd(), "owner", owner);
  }

  /**
   * Finds the launches whose events have not come. Tells the other plugins that this one is working.
   *
   * <p>After a break takes nothing for one round. The database was down for the other servers too, and first they have to
   * tell that they are working and what they have sent meanwhile. Call it from one thread at a time.
   */
  List<MissedLaunch> look() {
    if (!table.prepare()) {
      return List.of();
    }
    Set.copyOf(unsaved).forEach(this::save);
    database.update(TOUCH, Map.of("owner", owner));
    database.update(FORGET, Map.of());
    LocalDateTime now = readTime();
    boolean isAfterBreak = lastLook != null && lastLook.isBefore(now.minus(BREAK));
    lastLook = now;
    List<MissedLaunch> found = isAfterBreak ? List.of() : database.query(FIND, Map.of(), (row, index) -> new MissedLaunch(
        row.getLong("id"), row.getLong("project_id"),
        createLink(row.getString("address"), row.getString("name"), row.getLong("id"))));
    Set<Long> merged = untold.leaveOut();
    return found.stream().filter(launch -> !merged.contains(launch.id())).toList();
  }

  /**
   * The clock of the database goes on while this computer sleeps.
   */
  LocalDateTime readTime() {
    return database.queryForObject("SELECT " + NOW, Map.of(), LocalDateTime.class);
  }

  /**
   * An event has the address of ReportPortal, and the plugin has no other source of it. Call it only with a link from an
   * event: a user may send any link to a command.
   */
  synchronized void rememberAddress(String link) {
    String found = StringUtils.substringBefore(StringUtils.defaultString(link), "#");
    if (table.isReady() && !found.isEmpty() && !found.equals(address) && !found.equals(link)) {
      address = found;
      try {
        database.update(SAVE_ADDRESS, Map.of("address", found));
      } catch (RuntimeException e) {
        LOGGER.warn("The address of ReportPortal is not saved, reports without an event may have no links", e);
      }
    }
  }

  /**
   * Leaves what is not reported to the next plugin at once.
   */
  public void release() {
    try {
      if (table.isReady()) {
        Set.copyOf(unsaved).forEach(this::save);
        database.update(RELEASE, Map.of("owner", owner));
      }
    } catch (RuntimeException e) {
      LOGGER.warn("The launches that are not reported yet are not left to the next start of the plugin", e);
    }
  }

  private static String createLink(String address, String project, long launchId) {
    return address.isEmpty() ? "" : address + "#" + project + "/launches/all/" + launchId;
  }

  private static Set<Long> readIds(String text) {
    return Stream.of(StringUtils.split(text, ",")).map(Long::valueOf).collect(Collectors.toSet());
  }
}
