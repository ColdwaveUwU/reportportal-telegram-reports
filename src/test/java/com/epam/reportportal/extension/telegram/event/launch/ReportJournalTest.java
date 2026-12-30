package com.epam.reportportal.extension.telegram.event.launch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.TestLog;
import com.epam.reportportal.extension.telegram.event.launch.ReportJournal.MissedLaunch;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.datasource.DelegatingDataSource;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class ReportJournalTest extends JournalFixture {

  @Test
  void letsOnePluginReportAnEnd() {
    finish(5, 3);
    ReportJournal first = watchFromHourAgo();
    ReportJournal second = new ReportJournal(source);
    Claim claim = first.claim(5L).orElseThrow();
    assertEquals(Set.of(), claim.getReported());
    assertEquals(Optional.empty(), second.claim(5L));
    assertEquals(Optional.empty(), first.claim(5L), "a second event about the same end");
    first.mark(claim, Set.of());
    assertEquals(Optional.empty(), second.claim(5L));

    finish(5, 1);
    assertTrue(second.claim(5L).isPresent(), "a rerun has an end of its own");
    database.update("UPDATE launch SET status = 'IN_PROGRESS', end_time = NULL");
    assertEquals(Optional.empty(), first.claim(5L));
  }

  @Test
  void onlyOneOfManyTakesLaunch() throws Exception {
    finish(5, 3);
    int plugins = 8;
    CyclicBarrier start = new CyclicBarrier(plugins);
    ExecutorService threads = Executors.newFixedThreadPool(plugins);
    try {
      List<Future<Boolean>> claims = IntStream.range(0, plugins).mapToObj(number -> threads.submit(() -> {
        ReportJournal journal = new ReportJournal(source);
        start.await();
        return journal.claim(5L).isPresent();
      })).toList();
      int taken = 0;
      for (Future<Boolean> claim : claims) {
        taken += claim.get() ? 1 : 0;
      }
      assertEquals(1, taken);
    } finally {
      threads.shutdownNow();
    }
  }

  @Test
  void takesOverWhatStoppedPluginHasLeft() {
    finish(3, 3);
    finish(4, 3);
    ReportJournal stopped = watchFromHourAgo();
    Claim claim = stopped.claim(3L).orElseThrow();
    claim.expect(Set.of(7L, 8L));
    stopped.mark(claim, Set.of(7L));
    Claim done = stopped.claim(4L).orElseThrow();
    done.expect(Set.of(7L, 8L));
    stopped.mark(done, Set.of(7L));
    stopped.mark(done, Set.of(8L));

    ReportJournal next = new ReportJournal(source);
    assertEquals(List.of(), next.look(), "it is still working");
    stopped.release();
    assertEquals(List.of(3L), next.look().stream().map(MissedLaunch::id).toList());
    assertEquals(Set.of(7L), next.claim(3L).orElseThrow().getReported(), "the message of rule 7 is not sent again");
    assertEquals(Optional.empty(), next.claim(4L));
  }

  /**
   * A server that has crashed releases nothing.
   */
  @Test
  void takesOverWhatNobodyTouches() {
    finish(3, 5);
    ReportJournal crashed = watchFromHourAgo();
    crashed.claim(3L);
    database.update("UPDATE telegram_report SET touched_at = touched_at - INTERVAL '4 minutes'");
    crashed.look();
    assertEquals(Optional.empty(), new ReportJournal(source).claim(3L), "it has touched its launches");
    database.update("UPDATE telegram_report SET touched_at = touched_at - INTERVAL '4 minutes'");
    assertTrue(new ReportJournal(source).claim(3L).isPresent());
  }

  /**
   * The database was down for this server, and another one has taken the launch.
   */
  @Test
  void keepsOnlyWhatIsStillItsOwn() {
    finish(3, 5);
    ReportJournal slow = watchFromHourAgo();
    Claim claim = slow.claim(3L).orElseThrow();
    assertTrue(slow.keep(claim));
    database.update("UPDATE telegram_report SET touched_at = touched_at - INTERVAL '4 minutes'");
    assertTrue(slow.keep(claim), "nobody has taken it yet");
    assertEquals(Optional.empty(), new ReportJournal(source).claim(3L), "and now nobody may");
    database.update("UPDATE telegram_report SET touched_at = touched_at - INTERVAL '4 minutes'");
    ReportJournal quick = new ReportJournal(source);
    Claim taken = quick.claim(3L).orElseThrow();
    assertFalse(slow.keep(claim));
    slow.mark(claim, Set.of(7L));
    assertEquals(false, database.queryForObject("SELECT is_done FROM telegram_report WHERE launch_id = 3", Boolean.class));
    quick.release();
    assertFalse(quick.keep(taken), "it is stopped");
  }

  @Test
  void writesMarkLaterWhenItCannotNow() {
    finish(3, 5);
    ReportJournal journal = watchFromHourAgo();
    Claim claim = journal.claim(3L).orElseThrow();
    claim.expect(Set.of(7L));
    try (TestLog log = new TestLog(ReportJournal.class, ReportTable.class)) {
      database.execute("ALTER TABLE telegram_report RENAME TO other");
      journal.mark(claim, Set.of(7L));
      assertEquals(1, log.getMessages().size());
    } finally {
      database.execute("ALTER TABLE other RENAME TO telegram_report");
    }
    journal.look();
    assertEquals("7 true", database.queryForObject(
        "SELECT reported_rules || ' ' || is_done FROM telegram_report WHERE launch_id = 3", String.class));
  }

  @Test
  void knowsWhetherLaunchHasNewerEnd() {
    finish(3, 5);
    ReportJournal journal = watchFromHourAgo();
    Claim claim = journal.claim(3L).orElseThrow();
    assertTrue(journal.isLastEnd(claim));
    finish(3, 4);
    assertFalse(journal.isLastEnd(claim));
  }

  @Test
  void forgetsOldLaunchesAndNeverItsFirstStart() {
    ReportJournal journal = watchFromHourAgo();
    finish(3, 3);
    journal.claim(3L);
    database.update("UPDATE telegram_report SET end_time = end_time - INTERVAL '2 days', "
        + "touched_at = touched_at - INTERVAL '2 days'");
    new ReportJournal(source).look();
    assertEquals(List.of(0L), database.queryForList("SELECT launch_id FROM telegram_report", Long.class));
  }

  /**
   * Then every event is reported, as if there were no journal.
   */
  @Test
  void worksWithoutTable() {
    String url = postgres.getJdbcUrl("reader", "postgres");
    try (TestLog log = new TestLog(ReportJournal.class, ReportTable.class)) {
      ReportJournal journal = new ReportJournal(new DriverManagerDataSource(url));
      Claim claim = journal.claim(5L).orElseThrow();
      assertTrue(journal.keep(claim));
      journal.mark(claim, Set.of(1L));
      assertTrue(journal.claim(5L).isPresent());
      assertEquals(List.of(), journal.look());
      journal.release();
      assertEquals(1, log.getMessages().size(), log.getMessages().toString());
      assertFalse(log.getMessages().getFirst().isEmpty());
    }
  }

  /**
   * A later version of ReportPortal may change its tables.
   */
  @Test
  void letsEventsThroughWhenLaunchesCannotBeRead() {
    try (TestLog log = new TestLog(ReportJournal.class, ReportTable.class)) {
      ReportJournal journal = watchFromHourAgo();
      database.execute("ALTER TABLE launch RENAME TO other");
      assertTrue(journal.claim(5L).isPresent());
      assertTrue(journal.claim(5L).isPresent());
      assertEquals(1, log.getMessages().size(), log.getMessages().toString());
    } finally {
      database.execute("ALTER TABLE IF EXISTS other RENAME TO launch");
    }
  }

  /**
   * The database has written the claim, and the connection breaks before the answer. The reading is repeated then.
   */
  @Test
  void takesAgainWhatItMayHaveTaken() {
    finish(3, 5);
    watchFromHourAgo();
    AtomicBoolean isBroken = new AtomicBoolean(true);
    ReportJournal journal = new ReportJournal(new DelegatingDataSource(source) {
      @Override
      public Connection getConnection() throws SQLException {
        return breakAfterClaim(super.getConnection(), isBroken);
      }
    });
    assertThrows(DataAccessException.class, () -> journal.claim(3L));
    assertEquals(1, database.queryForObject("SELECT count(*) FROM telegram_report WHERE launch_id = 3", Integer.class));
    assertTrue(journal.claim(3L).isPresent());
    assertEquals(Optional.empty(), journal.claim(3L), "now it is known");
  }

  private static Connection breakAfterClaim(Connection connection, AtomicBoolean isBroken) {
    return proxy(Connection.class, connection, (result, arguments) -> !(result instanceof PreparedStatement statement)
        || !String.valueOf(arguments[0]).startsWith("INSERT INTO telegram_report AS") ? result
        : proxy(PreparedStatement.class, statement, (rows, nothing) -> {
          if (rows instanceof ResultSet && isBroken.getAndSet(false)) {
            throw new SQLException("The connection is reset", "08006");
          }
          return rows;
        }));
  }

  private interface Answer {

    Object change(Object result, Object[] arguments) throws SQLException;
  }

  private static <T> T proxy(Class<T> type, T target, Answer answer) {
    return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, arguments) -> {
      try {
        return answer.change(method.invoke(target, arguments), arguments);
      } catch (InvocationTargetException e) {
        throw e.getCause();
      }
    }));
  }

  /**
   * A row that is released belongs to the next plugin, even if this one looks once more. A row of a deleted launch is never
   * done, and it is left alone after a day.
   */
  @Test
  void touchesOnlyWhatItStillReports() {
    finish(3, 5);
    finish(4, 5);
    ReportJournal journal = watchFromHourAgo();
    journal.claim(3L);
    journal.release();
    journal.claim(4L);
    database.update("UPDATE telegram_report SET end_time = end_time - INTERVAL '25 hours', "
        + "touched_at = touched_at - INTERVAL '25 hours' WHERE launch_id = 4");
    journal.look();
    assertEquals(List.of("-infinity"), database.queryForList(
        "SELECT touched_at::text FROM telegram_report WHERE launch_id <> 0", String.class), "4 is forgotten");
  }

  @Test
  void savesMarksBeforeItLeavesTheRest() {
    finish(3, 5);
    ReportJournal journal = watchFromHourAgo();
    Claim claim = journal.claim(3L).orElseThrow();
    claim.expect(Set.of(7L));
    try (TestLog log = new TestLog(ReportJournal.class, ReportTable.class)) {
      database.execute("ALTER TABLE telegram_report RENAME TO other");
      journal.mark(claim, Set.of(7L));
      assertEquals(1, log.getMessages().size());
    } finally {
      database.execute("ALTER TABLE other RENAME TO telegram_report");
    }
    journal.release();
    assertEquals(List.of(), new ReportJournal(source).look());
  }
}
