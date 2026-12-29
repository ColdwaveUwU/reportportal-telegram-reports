package com.epam.reportportal.extension.telegram.command;

import com.epam.reportportal.extension.CommonPluginCommand;
import com.epam.reportportal.extension.telegram.utils.ReadOnlySession;
import java.util.Map;

/**
 * Runs a command so that Hibernate does not write back the entities the command reads. The plugin wraps every command, so
 * the author of a new command cannot forget the protection.
 *
 * <p>A command must not change an entity: the change would not get to the database, and no error would tell about it. A
 * command that has to save something uses SQL, as {@code SentMessages} does.
 */
public class ReadOnlyCommand<T> implements CommonPluginCommand<T> {

  private final CommonPluginCommand<T> command;
  private final ReadOnlySession session;

  public ReadOnlyCommand(CommonPluginCommand<T> command, ReadOnlySession session) {
    this.command = command;
    this.session = session;
  }

  @Override
  public String getName() {
    return command.getName();
  }

  @Override
  public T executeCommand(Map<String, Object> params) {
    return session.run(() -> command.executeCommand(params));
  }
}
