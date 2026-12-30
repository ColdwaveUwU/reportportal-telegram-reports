package com.epam.reportportal.extension.telegram.event.launch;

import com.epam.reportportal.extension.telegram.launch.ReportedLaunch;
import java.util.HashMap;
import java.util.Map;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/**
 * The addresses of ReportPortal by projects, for the launches whose events are lost. The plugin has no other source of an
 * address than an event, and ReportPortal takes it from the request that has finished the launch. So whoever finishes a
 * launch may name any address, and it must not get into the reports of other projects.
 *
 * <p>An address is a row of {@code telegram_report} with the id of the project below zero in place of a launch. Such a row
 * is done and its end is in the endless future, so the versions up to 1.0.9, which may use the same table on other servers,
 * neither read nor delete it.
 */
class ProjectAddresses {

  /**
   * Finds the row for the project of a launch in a query where {@code l} is the launch and {@code known} is this table.
   */
  static final String IS_OF_LAUNCH = "known.launch_id = -l.project_id AND known.end_time = 'infinity'";

  private static final Logger LOGGER = LoggerFactory.getLogger(ProjectAddresses.class);
  private static final String SAVE = "INSERT INTO telegram_report AS known (launch_id, end_time, owner, is_done) "
      + "VALUES (:row, 'infinity', :address, TRUE) "
      + "ON CONFLICT (launch_id, end_time) DO UPDATE SET owner = EXCLUDED.owner WHERE known.owner <> EXCLUDED.owner";

  private final NamedParameterJdbcTemplate database;
  private final Map<Long, String> saved = new HashMap<>();

  ProjectAddresses(NamedParameterJdbcTemplate database) {
    this.database = database;
  }

  /**
   * @param link the address of a launch page. Take it only from an event: a user may send any link to a command
   */
  synchronized void remember(Long projectId, String link) {
    String address = StringUtils.substringBefore(StringUtils.defaultString(link), "#");
    boolean isPage = !address.isEmpty() && !address.equals(link) && address.length() <= ReportedLaunch.LONGEST_LINK;
    if (!isPage || address.equals(saved.put(projectId, address))) {
      return;
    }
    try {
      database.update(SAVE, Map.of("row", -projectId, "address", address));
    } catch (RuntimeException e) {
      saved.remove(projectId);
      LOGGER.warn("The address of ReportPortal is not saved, reports without an event may have no links", e);
    }
  }
}
