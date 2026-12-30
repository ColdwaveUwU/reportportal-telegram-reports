package com.epam.reportportal.extension.telegram.command;

import static com.epam.reportportal.extension.telegram.TestRepositories.repository;
import static com.epam.reportportal.extension.telegram.TestUsers.user;

import com.epam.reportportal.extension.telegram.TestMessages;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison;
import com.epam.reportportal.extension.telegram.launch.EntityFinder;
import com.epam.ta.reportportal.commons.ReportPortalUser;
import com.epam.ta.reportportal.dao.LaunchRepository;
import com.epam.ta.reportportal.entity.ItemAttribute;
import com.epam.ta.reportportal.entity.enums.LaunchModeEnum;
import com.epam.ta.reportportal.entity.enums.StatusEnum;
import com.epam.ta.reportportal.entity.launch.Launch;
import com.epam.ta.reportportal.entity.project.ProjectRole;
import com.epam.ta.reportportal.entity.user.UserRole;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

/**
 * The preview command with one launch.
 */
abstract class PreviewFixture {

  Supplier<Optional<LaunchComparison>> comparison = Optional::empty;
  ReportPortalUser user = user(UserRole.USER, ProjectRole.OPERATOR, 1L);
  LaunchModeEnum mode = LaunchModeEnum.DEFAULT;
  StatusEnum status = StatusEnum.FAILED;
  String launchDescription;
  Instant startTime;
  String platform = "windows";
  final PreviewMessageCommand command = new PreviewMessageCommand(
      new EntityFinder(null, repository(LaunchRepository.class, id -> id == 5 ? launch() : null)),
      TestMessages.builder((launchId, attributes) -> comparison.get()), TestMessages.TEMPLATES, new Rights(() -> user));

  Map<String, Object> preview(Object launchId, String template, Long projectId) {
    return preview(launchId, Map.of("messageTemplate", template), projectId);
  }

  Map<String, Object> preview(Object launchId, Map<String, Object> details, Long projectId) {
    Map<String, Object> params = new HashMap<>(details);
    params.putAll(Map.of("projectId", projectId, "projectName", "demo"));
    params.put("launchId", launchId);
    return command.executeCommand(params);
  }

  Launch launch() {
    Launch launch = new Launch(5L);
    launch.setProjectId(1L);
    launch.setMode(mode);
    launch.setStatus(status);
    launch.setStartTime(startTime);
    launch.setName("Desktop <1>");
    launch.setDescription(launchDescription);
    launch.setAttributes(Set.of(new ItemAttribute("platform", platform, false)));
    return launch;
  }
}
