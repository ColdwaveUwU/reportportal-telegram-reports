/*
 * Modified: part of reportportal-telegram-reports, based on plugin-telegram 1.1.0 by EPAM Systems.
 */
package com.epam.reportportal.extension.telegram;

import org.pf4j.Plugin;
import org.pf4j.PluginWrapper;

/**
 * PF4J needs this class with this constructor to load the plugin file. The plugin itself starts in
 * {@link TelegramPluginExtension}.
 *
 * @author Andrei Piankouski
 */
public class TelegramPlugin extends Plugin {

  public TelegramPlugin(PluginWrapper wrapper) {
    super(wrapper);
  }
}
