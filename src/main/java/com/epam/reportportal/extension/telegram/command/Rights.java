package com.epam.reportportal.extension.telegram.command;

import static com.epam.reportportal.rules.exception.ErrorType.ACCESS_DENIED;

import com.epam.reportportal.rules.exception.ReportPortalException;
import com.epam.ta.reportportal.commons.ReportPortalUser;
import com.epam.ta.reportportal.entity.project.ProjectRole;
import com.epam.ta.reportportal.entity.user.UserRole;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Checks what the current user may do. ReportPortal lets every user of a project run any command of a plugin, so the
 * commands check the role themselves.
 */
public class Rights {

  private final Supplier<ReportPortalUser> currentUser;

  /**
   * @param currentUser gives the user who runs the command, or null when the user is not known
   */
  public Rights(Supplier<ReportPortalUser> currentUser) {
    this.currentUser = currentUser;
  }

  public static Rights ofCurrentUser() {
    return new Rights(Rights::findCurrentUser);
  }

  private static ReportPortalUser findCurrentUser() {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    return authentication != null && authentication.getPrincipal() instanceof ReportPortalUser user ? user : null;
  }

  /**
   * @return the login of the user for the log
   */
  String getLogin() {
    return Optional.ofNullable(currentUser.get()).map(ReportPortalUser::getUsername).orElse("");
  }

  /**
   * Tells whether the user may change the rules of a project in ReportPortal.
   */
  boolean mayChangeRules(Long projectId) {
    return hasRole(projectId, ProjectRole.PROJECT_MANAGER);
  }

  void checkMayChangeRules(Long projectId) {
    if (!mayChangeRules(projectId)) {
      throw new ReportPortalException(ACCESS_DENIED, "The rules are changed by a manager of the project");
    }
  }

  void checkMaySendReports(Long projectId) {
    if (!hasRole(projectId, ProjectRole.MEMBER)) {
      throw new ReportPortalException(ACCESS_DENIED, "A report is sent by a member of the project");
    }
  }

  /**
   * ReportPortal never shows launches in the debug mode to operators.
   */
  void checkMaySeeDebugLaunches(Long projectId) {
    if (!hasRole(projectId, ProjectRole.CUSTOMER)) {
      throw new ReportPortalException(ACCESS_DENIED, "An operator does not see launches in the debug mode");
    }
  }

  /**
   * @param lowest the lowest project role that is enough; an administrator needs no role
   */
  private boolean hasRole(Long projectId, ProjectRole lowest) {
    ReportPortalUser user = currentUser.get();
    return user != null && (user.getUserRole() == UserRole.ADMINISTRATOR || user.getProjectDetails().values().stream()
        .anyMatch(details -> Objects.equals(details.getProjectId(), projectId) && details.getProjectRole() != null
            && details.getProjectRole().sameOrHigherThan(lowest)));
  }
}
