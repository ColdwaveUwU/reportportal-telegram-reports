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
package com.epam.reportportal.extension.telegram.rule;

import com.epam.ta.reportportal.entity.enums.ProjectAttributeEnum;
import com.epam.ta.reportportal.entity.project.Project;
import com.epam.ta.reportportal.entity.project.ProjectUtils;
import java.util.Map;
import org.apache.commons.lang3.BooleanUtils;

/**
 * Reads what is switched on in a project of ReportPortal.
 *
 * @author <a href="mailto:andrei_piankouski@epam.com">Andrei Piankouski</a>
 */
public final class ProjectSwitches {

  /**
   * The switch of this plugin. Its SQL script adds the switch to every project.
   */
  public static final String TELEGRAM = "notifications.telegram.enabled";

  private final Map<String, String> values;

  public ProjectSwitches(Project project) {
    values = ProjectUtils.getConfigParameters(project.getProjectAttributes());
  }

  /**
   * A project created after the plugin was loaded has no switch until the next load. It counts as switched on, because the
   * script will add it so.
   */
  public boolean isTelegramOn() {
    String telegram = values.get(TELEGRAM);
    return isOn(ProjectAttributeEnum.NOTIFICATIONS_ENABLED) && (telegram == null || BooleanUtils.toBoolean(telegram));
  }

  public boolean isAutoAnalysisOn() {
    return isOn(ProjectAttributeEnum.AUTO_ANALYZER_ENABLED);
  }

  private boolean isOn(ProjectAttributeEnum attribute) {
    return BooleanUtils.toBoolean(values.get(attribute.getAttribute()));
  }
}
