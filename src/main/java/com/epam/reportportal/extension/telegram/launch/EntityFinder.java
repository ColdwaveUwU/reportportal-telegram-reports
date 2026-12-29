/*
 * Copyright 2024 EPAM Systems
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
/*
 * Modified: part of reportportal-telegram-reports, based on plugin-telegram 1.1.0 by EPAM Systems.
 */
package com.epam.reportportal.extension.telegram.launch;

import com.epam.reportportal.rules.exception.ErrorType;
import com.epam.reportportal.rules.exception.ReportPortalException;
import com.epam.ta.reportportal.dao.LaunchRepository;
import com.epam.ta.reportportal.dao.ProjectRepository;
import com.epam.ta.reportportal.entity.launch.Launch;
import com.epam.ta.reportportal.entity.project.Project;
import java.util.Objects;
import java.util.Optional;

/**
 * Finds projects and launches by their ids. The {@code get} methods throw the "not found" error of ReportPortal.
 *
 * @author <a href="mailto:andrei_piankouski@epam.com">Andrei Piankouski</a>
 */
public class EntityFinder {

  private final ProjectRepository projectRepository;
  private final LaunchRepository launchRepository;

  public EntityFinder(ProjectRepository projectRepository, LaunchRepository launchRepository) {
    this.projectRepository = projectRepository;
    this.launchRepository = launchRepository;
  }

  public Optional<Project> findProject(Long projectId) {
    return projectRepository.findById(projectId);
  }

  public Project getProject(Long projectId) {
    return findProject(projectId).orElseThrow(() -> new ReportPortalException(ErrorType.PROJECT_NOT_FOUND, projectId));
  }

  public Optional<Launch> findLaunch(Long launchId) {
    return launchRepository.findById(launchId);
  }

  public Launch getLaunch(Long launchId) {
    return findLaunch(launchId).orElseThrow(() -> new ReportPortalException(ErrorType.LAUNCH_NOT_FOUND, launchId));
  }

  /**
   * A launch of another project is reported as not found too, so that the user does not learn it exists.
   */
  public Launch getLaunch(Long launchId, Long projectId) {
    return findLaunch(launchId).filter(launch -> Objects.equals(launch.getProjectId(), projectId))
        .orElseThrow(() -> new ReportPortalException(ErrorType.LAUNCH_NOT_FOUND, launchId));
  }
}
