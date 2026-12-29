package com.epam.reportportal.extension.telegram;

import com.epam.ta.reportportal.commons.ReportPortalUser;
import com.epam.ta.reportportal.entity.project.ProjectRole;
import com.epam.ta.reportportal.entity.user.UserRole;
import java.util.Map;
import java.util.Set;

public final class TestUsers {

  private TestUsers() {
  }

  public static ReportPortalUser user(UserRole role, ProjectRole projectRole, Long projectId) {
    return ReportPortalUser.userBuilder().withUserName("tester").withPassword("").withAuthorities(Set.of())
        .withUserId(1L).withActive(true).withUserRole(role).withEmail("tester@example.com")
        .withProjectDetails(Map.of("p", new ReportPortalUser.ProjectDetails(projectId, "p", projectRole))).build();
  }
}
