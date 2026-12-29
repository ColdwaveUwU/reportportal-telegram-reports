package com.epam.reportportal.extension.telegram.message;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Reads the default templates from the files of the plugin. A rule uses them when it has no template of its own.
 */
public class DefaultTemplates {

  private static final String MESSAGE = "template.txt";
  private static final String REPLY = "reply.txt";

  private final Path folder;

  public DefaultTemplates(Path folder) {
    this.folder = folder;
  }

  public String getMessage() {
    return read(MESSAGE);
  }

  /**
   * @return the template of the reply about the finished triage
   */
  public String getReply() {
    return read(REPLY);
  }

  private String read(String file) {
    try {
      return Files.readString(folder.resolve(file));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
