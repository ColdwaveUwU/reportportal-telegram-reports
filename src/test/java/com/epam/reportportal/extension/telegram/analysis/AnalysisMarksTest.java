package com.epam.reportportal.extension.telegram.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import com.epam.reportportal.extension.telegram.DatabaseFixture;
import com.epam.reportportal.extension.telegram.analysis.AnalysisMarks.Marks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AnalysisMarksTest extends DatabaseFixture {

  private final AnalysisMarks marks = new AnalysisMarks(source);

  @BeforeAll
  static void createTables() {
    createTablesOfLaunches();
  }

  /**
   * Launch 1 has three tests to investigate and one test with a defect. The columns of the analyzer may be empty in old
   * launches.
   */
  @BeforeEach
  void createLaunches() {
    database.execute("TRUNCATE launch, test_item, test_item_results, issue CASCADE");
    database.update("INSERT INTO launch SELECT id, 1, 'Desktop', id, now(), 'DEFAULT', 'FAILED' "
        + "FROM generate_series(1, 3) id");
    for (int id = 1; id <= 4; id++) {
      failedTest(id, 1, id == 4 ? 2 : 1);
    }
    database.update("UPDATE issue SET auto_analyzed = NULL, ignore_analyzer = NULL WHERE issue_id <= 2");
    failedTest(5, 2, 1);
  }

  @Test
  void countsTestsAnalyzerMayStillMark() {
    assertEquals(3, marks.read(1L).toInvestigate());
    database.update("UPDATE issue SET ignore_analyzer = TRUE WHERE issue_id = 1");
    assertEquals(2, marks.read(1L).toInvestigate());
    assertEquals(new Marks(0, ""), marks.read(3L));
  }

  @Test
  void changesWithAnyMarkOfLaunch() {
    for (String change : new String[]{"issue_type = 2 WHERE issue_id = 1", "auto_analyzed = TRUE WHERE issue_id = 1",
        "auto_analyzed = TRUE WHERE issue_id = 4", "issue_type = 1 WHERE issue_id = 4"}) {
      String before = marks.read(1L).digest();
      database.update("UPDATE issue SET " + change);
      assertNotEquals(before, marks.read(1L).digest(), change);
    }
  }

  @Test
  void staysSameWhileNothingIsMarked() {
    Marks before = marks.read(1L);
    database.update("UPDATE issue SET auto_analyzed = FALSE, ignore_analyzer = FALSE WHERE issue_id = 1");
    database.update("UPDATE issue SET issue_type = 2 WHERE issue_id = 5");
    assertEquals(before, marks.read(1L), "neither an empty column nor another launch is a mark");
  }

  private static void failedTest(int id, int launchId, int issueType) {
    database.update("INSERT INTO test_item (item_id, launch_id) VALUES (?, ?)", id, launchId);
    database.update("INSERT INTO test_item_results VALUES (?, 'FAILED')", id);
    database.update("INSERT INTO issue (issue_id, issue_type) VALUES (?, ?)", id, issueType);
  }
}
