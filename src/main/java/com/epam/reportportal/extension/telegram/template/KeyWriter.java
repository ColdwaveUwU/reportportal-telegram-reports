package com.epam.reportportal.extension.telegram.template;

import java.util.Optional;

/**
 * Finds the values of a template by their keys and writes them.
 */
public interface KeyWriter {

  /**
   * @return empty when there is no such key
   */
  Optional<Value> find(String key);

  /**
   * @param value  the value of the key
   * @param format empty when the template has no format
   * @return Telegram HTML
   */
  String write(String key, Value value, String format);

  /**
   * @return empty when there is no such key
   */
  default Optional<String> write(String key, String format) {
    return find(key).map(value -> write(key, value, format));
  }
}
