package com.epam.reportportal.extension.telegram.launch;

import static com.epam.reportportal.extension.telegram.TestRepositories.repository;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.epam.reportportal.extension.telegram.TestLaunches;
import com.epam.reportportal.rules.exception.ErrorType;
import com.epam.reportportal.rules.exception.ReportPortalException;
import com.epam.ta.reportportal.dao.LaunchRepository;
import com.epam.ta.reportportal.dao.ProjectRepository;
import com.epam.ta.reportportal.entity.project.Project;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class EntityFinderTest {

  private final EntityFinder entities = new EntityFinder(
      repository(ProjectRepository.class, Map.of(1L, new Project(1L, "demo"))::get),
      repository(LaunchRepository.class, Map.of(5L, TestLaunches.launch(5))::get));

  @Test
  void saysWhatIsNotFound() {
    assertEquals("demo", entities.getProject(1L).getName());
    assertEquals(5, entities.getLaunch(5L).getId());
    assertEquals(5, entities.getLaunch(5L, 1L).getId());
    assertNotFound(ErrorType.PROJECT_NOT_FOUND, () -> entities.getProject(2L));
    assertNotFound(ErrorType.LAUNCH_NOT_FOUND, () -> entities.getLaunch(6L));
    assertEquals(Optional.empty(), entities.findLaunch(6L));
    assertEquals(Optional.empty(), entities.findProject(2L));
    assertNotFound(ErrorType.LAUNCH_NOT_FOUND, () -> entities.getLaunch(5L, 2L));
  }

  private static void assertNotFound(ErrorType expected, Executable search) {
    assertEquals(expected, assertThrows(ReportPortalException.class, search).getErrorType());
  }
}
