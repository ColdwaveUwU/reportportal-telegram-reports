package com.epam.reportportal.extension.telegram.command;

import static com.epam.reportportal.rules.exception.ErrorType.ACCESS_DENIED;

import com.epam.reportportal.rules.exception.ReportPortalException;
import com.epam.ta.reportportal.commons.ReportPortalUser;
import com.epam.ta.reportportal.entity.project.ProjectRole;
import com.epam.ta.reportportal.entity.user.UserRole;
import java.util.Objects;

/**
 * Looks at the role of a user: ReportPortal lets every user of a project run any command of a plugin.
 */
final class Rights {

  private Rights() {
  }

  /**
   * @param lowest the lowest role in the project that will do; an administrator needs none
   */
  static boolean hasRole(ReportPortalUser user, Object projectId, ProjectRole lowest) {
    return user != null && (user.getUserRole() == UserRole.ADMINISTRATOR || user.getProjectDetails().values().stream()
        .anyMatch(details -> Objects.equals(details.getProjectId(), projectId) && details.getProjectRole() != null
            && details.getProjectRole().sameOrHigherThan(lowest)));
  }

  /**
   * Those who may change the rules of a project in ReportPortal.
   */
  static boolean mayChangeRules(ReportPortalUser user, Object projectId) {
    return hasRole(user, projectId, ProjectRole.PROJECT_MANAGER);
  }

  static void checkMayChangeRules(ReportPortalUser user, Object projectId) {
    if (!mayChangeRules(user, projectId)) {
      throw new ReportPortalException(ACCESS_DENIED, "The rules are changed by a manager of the project");
    }
  }
}
