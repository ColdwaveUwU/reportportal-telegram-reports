package com.epam.reportportal.extension.telegram.event.launch;

import com.epam.reportportal.extension.telegram.DatabaseFixture;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;

/**
 * The tables of ReportPortal that the journal reads.
 */
abstract class JournalFixture extends DatabaseFixture {

  @BeforeAll
  static void createTables() {
    database.execute("CREATE TABLE project (id BIGINT PRIMARY KEY, name VARCHAR); "
        + "CREATE TABLE launch (id BIGINT PRIMARY KEY, project_id BIGINT, status VARCHAR, mode VARCHAR, "
        + "end_time TIMESTAMP, start_time TIMESTAMP DEFAULT (now() AT TIME ZONE 'UTC')); "
        + "INSERT INTO project VALUES (1, 'demo'); REVOKE CREATE ON SCHEMA public FROM PUBLIC; CREATE ROLE reader LOGIN; "
        + "GRANT SELECT ON ALL TABLES IN SCHEMA public TO reader");
  }

  @BeforeEach
  void clear() {
    database.execute("DROP TABLE IF EXISTS telegram_report; TRUNCATE launch");
  }

  /**
   * @return a journal that has been started an hour ago
   */
  static ReportJournal watchFromHourAgo() {
    ReportJournal journal = new ReportJournal(source);
    journal.look();
    database.update("UPDATE telegram_report SET end_time = end_time - INTERVAL '1 hour'");
    return journal;
  }

  /**
   * A launch that is not finished yet is made running.
   */
  static void begin(long launch, int minutesAgo) {
    database.update("INSERT INTO launch (id, project_id, status, mode) VALUES (?, 1, 'IN_PROGRESS', 'DEFAULT') "
        + "ON CONFLICT DO NOTHING", launch);
    database.update("UPDATE launch SET start_time = now() AT TIME ZONE 'UTC' - make_interval(mins => ?) WHERE id = ?",
        minutesAgo, launch);
  }

  static void finish(long launch, int minutesAgo) {
    database.update("INSERT INTO launch (id, project_id, status, mode, end_time) VALUES (?, 1, 'FAILED', 'DEFAULT', "
        + "now() AT TIME ZONE 'UTC' - make_interval(mins => ?)) "
        + "ON CONFLICT (id) DO UPDATE SET end_time = EXCLUDED.end_time, status = 'FAILED'", launch, minutesAgo);
  }
}
