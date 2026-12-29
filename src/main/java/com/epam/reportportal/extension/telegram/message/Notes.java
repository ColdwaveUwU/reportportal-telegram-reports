package com.epam.reportportal.extension.telegram.message;

import java.util.ArrayList;
import java.util.List;

/**
 * Collects notes for the author of a message: what was shortened and why there is no comparison. Every part of the plugin
 * adds its note at once, so the notes keep the order of events.
 */
public final class Notes {

  private final List<String> all = new ArrayList<>();

  void add(String note) {
    all.add(note);
  }

  /**
   * @return a copy of the notes added so far
   */
  public List<String> getAll() {
    return List.copyOf(all);
  }
}
