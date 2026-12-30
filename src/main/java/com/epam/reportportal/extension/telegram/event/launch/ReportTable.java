package com.epam.reportportal.extension.telegram.event.launch;

import com.epam.reportportal.extension.telegram.utils.DatabaseErrors;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/**
 * The table of {@link ReportJournal}. The plugin creates it when it needs it for the first time.
 */
class ReportTable {

  private static final Logger LOGGER = LoggerFactory.getLogger(ReportTable.class);

  /**
   * One row for each end of a launch. The row of the launch 0 says since when the plugin looks after launches; the versions
   * up to 1.0.9 also keep an address of ReportPortal in it, which this one does not use, see {@link ProjectAddresses}.
   * Without this row the first start would report launches that have finished before it. The lock lets one server create the
   * table while the others wait. The table has no foreign keys, see {@code SentMessages}.
   */
  private static final String PREPARE = """
      DO $$
      BEGIN
          IF to_regclass('telegram_report') IS NULL THEN
              PERFORM pg_advisory_xact_lock(hashtext('telegram_report'));
              CREATE TABLE IF NOT EXISTS telegram_report (
                  launch_id BIGINT NOT NULL,
                  end_time TIMESTAMP NOT NULL,
                  owner VARCHAR NOT NULL,
                  touched_at TIMESTAMP NOT NULL DEFAULT (now() AT TIME ZONE 'UTC'),
                  reported_rules VARCHAR NOT NULL DEFAULT '',
                  is_done BOOLEAN NOT NULL DEFAULT FALSE,
                  PRIMARY KEY (launch_id, end_time)
              );
              INSERT INTO telegram_report (launch_id, end_time, owner, is_done)
              SELECT 0, now() AT TIME ZONE 'UTC', '', TRUE
              WHERE NOT EXISTS (SELECT 1 FROM telegram_report WHERE launch_id = 0);
          END IF;
      END
      $$""";
  /**
   * After a long break the plugin begins as at the first start. Another version may have reported the launches of the break.
   */
  private static final String RESUME = "UPDATE telegram_report SET end_time = " + ReportJournal.NOW + ", touched_at = "
      + ReportJournal.NOW + " WHERE launch_id = 0 AND touched_at < " + ReportJournal.NOW + " - INTERVAL '5 minutes'";

  private final NamedParameterJdbcTemplate database;
  private boolean isReady;
  private boolean isUnusable;
  private boolean isWarned;

  ReportTable(NamedParameterJdbcTemplate database) {
    this.database = database;
  }

  synchronized boolean isReady() {
    return isReady;
  }

  /**
   * @return false when the plugin has to do without the table until its next start
   * @throws RuntimeException when the database is down for a moment
   */
  synchronized boolean prepare() {
    if (isReady || isUnusable) {
      return isReady;
    }
    try {
      database.getJdbcOperations().execute(PREPARE);
      database.update(RESUME, Map.of());
      isReady = true;
    } catch (RuntimeException e) {
      if (DatabaseErrors.mayPass(e)) {
        throw e;
      }
      isUnusable = true;
      warnOnce(e);
    }
    return isReady;
  }

  /**
   * The log has one line about it until the next start.
   */
  synchronized void warnOnce(RuntimeException error) {
    if (!isWarned) {
      LOGGER.warn("The plugin cannot use its table telegram_report: launches are reported only by the events of "
          + "ReportPortal, and some events may be lost", error);
      isWarned = true;
    }
  }
}
