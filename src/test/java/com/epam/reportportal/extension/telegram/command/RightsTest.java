package com.epam.reportportal.extension.telegram.command;

import static com.epam.reportportal.extension.telegram.TestUsers.user;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.rules.exception.ReportPortalException;
import com.epam.ta.reportportal.commons.ReportPortalUser;
import com.epam.ta.reportportal.entity.project.ProjectRole;
import com.epam.ta.reportportal.entity.user.UserRole;
import org.junit.jupiter.api.Test;

class RightsTest {

  private ReportPortalUser user;
  private final Rights rights = new Rights(() -> user);

  @Test
  void areOfUserWhoRunsCommandNow() {
    assertThrows(ReportPortalException.class, () -> rights.checkMaySendReports(1L));
    user = user(UserRole.USER, ProjectRole.MEMBER, 1L);
    assertDoesNotThrow(() -> rights.checkMaySendReports(1L));
    assertThrows(ReportPortalException.class, () -> rights.checkMaySendReports(2L));
    assertFalse(rights.mayChangeRules(1L));
    user = user(UserRole.USER, ProjectRole.PROJECT_MANAGER, 1L);
    assertTrue(rights.mayChangeRules(1L));
  }

  @Test
  void areNoneWithoutRole() {
    user = user(UserRole.USER, null, 1L);
    assertFalse(rights.mayChangeRules(1L));
    assertThrows(ReportPortalException.class, () -> rights.checkMaySeeDebugLaunches(1L));
    user = user(UserRole.ADMINISTRATOR, null, 1L);
    assertTrue(rights.mayChangeRules(1L));
  }
}
