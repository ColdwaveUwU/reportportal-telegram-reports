package com.epam.reportportal.extension.telegram.launch;

import com.epam.ta.reportportal.entity.ItemAttribute;
import com.epam.ta.reportportal.entity.launch.Launch;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Reads the attributes of a launch. The next version of ReportPortal stores them in another place. Then
 * {@code LaunchComparator} has to change too, because it reads the attributes by its own query.
 */
public final class LaunchAttributes {

  /**
   * @param key null when the attribute has only a value
   */
  public record Attribute(String key, String value) {

    @Override
    public String toString() {
      return key == null ? value : key + ":" + value;
    }
  }

  private LaunchAttributes() {
  }

  /**
   * @return the attributes that users see, without the system attributes of the agents
   */
  public static List<Attribute> findVisible(Launch launch) {
    return read(launch).filter(attribute -> !Boolean.TRUE.equals(attribute.isSystem()))
        .map(attribute -> new Attribute(attribute.getKey(), attribute.getValue())).toList();
  }

  /**
   * @return the values of a key in alphabetical order, including system attributes: launches are compared by them too
   */
  public static List<String> findValues(Launch launch, String key) {
    return read(launch).filter(attribute -> Objects.equals(attribute.getKey(), key)).map(ItemAttribute::getValue).sorted()
        .toList();
  }

  /**
   * Tells whether the launch has a system attribute with this key. Users do not see such attributes, so a message must not
   * show the values of the key.
   */
  public static boolean isHidden(Launch launch, String key) {
    return read(launch).anyMatch(attribute -> Objects.equals(attribute.getKey(), key)
        && Boolean.TRUE.equals(attribute.isSystem()));
  }

  private static Stream<ItemAttribute> read(Launch launch) {
    return Stream.ofNullable(launch.getAttributes()).flatMap(Set::stream);
  }
}
