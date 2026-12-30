package com.epam.reportportal.extension.telegram.analysis;

import java.util.HashSet;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Writes to the log the launches whose messages are not sent because the plugin is stopped. Several parts of the plugin
 * may hold the same launch, but the log names it once. The next start of the plugin takes these launches up, see
 * {@code ReportJournal}.
 */
public class StoppedLaunches {

  private static final Logger LOGGER = LoggerFactory.getLogger(StoppedLaunches.class);

  private final Set<Long> named = new HashSet<>();

  public synchronized void name(Long launchId) {
    if (named.add(launchId)) {
      LOGGER.error("The messages of launch {} are not sent yet: the plugin is stopped", launchId);
    }
  }
}
