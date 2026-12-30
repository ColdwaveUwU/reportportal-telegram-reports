package com.epam.reportportal.extension.telegram.message;

import com.epam.reportportal.extension.telegram.comparison.LaunchComparator;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison;
import com.epam.reportportal.extension.telegram.launch.LaunchAttributes;
import com.epam.ta.reportportal.entity.launch.Launch;
import java.util.List;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Compares a launch with the previous one when a value of the comparison is needed. When there is no comparison, it adds a
 * note: the lines with these values are hidden, and the user should know why.
 */
final class NotedComparison implements Supplier<Optional<LaunchComparison>> {

  private static final Logger LOGGER = LoggerFactory.getLogger(NotedComparison.class);

  private final Launch launch;
  private final List<String> attributes;
  private final BiFunction<Long, List<String>, Optional<LaunchComparison>> comparator;
  private final Notes notes;

  /**
   * @param attributes the keys of the attributes that must have the same values in the previous launch
   */
  NotedComparison(Launch launch, List<String> attributes,
      BiFunction<Long, List<String>, Optional<LaunchComparison>> comparator, Notes notes) {
    this.launch = launch;
    this.attributes = attributes;
    this.comparator = comparator;
    this.notes = notes;
  }

  /**
   * @return empty when there is no previous launch
   * @throws RuntimeException when the comparison fails
   */
  @Override
  public Optional<LaunchComparison> get() {
    if (launch.getId() == null) {
      return Optional.empty();
    }
    try {
      Optional<LaunchComparison> comparison = comparator.apply(launch.getId(), attributes);
      if (comparison.isEmpty()) {
        notes.add(describeMissing());
      }
      return comparison;
    } catch (RuntimeException e) {
      LOGGER.warn("Launch {} is not compared with the previous one", launch.getId(), e);
      notes.add("There is no comparison: it failed, the reason is in the log of service-api");
      throw e;
    }
  }

  private String describeMissing() {
    String required = attributes.stream().filter(LaunchComparator::isRequired)
        .map(this::describeAttribute).collect(Collectors.joining(" and "));
    return String.format("There is nothing to compare with: the project has no earlier finished launch \"%s\"%s",
        launch.getName(), required.isEmpty() ? "" : " with " + required);
  }

  private String describeAttribute(String key) {
    return LaunchAttributes.isHidden(launch, key) ? "the same " + key
        : key + " " + StringUtils.defaultIfEmpty(String.join(", ", LaunchAttributes.findValues(launch, key)), "not set");
  }
}
