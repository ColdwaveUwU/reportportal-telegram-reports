package com.epam.reportportal.extension.telegram.launch;

import com.epam.reportportal.extension.telegram.launch.LaunchAttributes.Attribute;
import com.epam.reportportal.extension.telegram.template.Elapsed;
import com.epam.reportportal.extension.telegram.template.Flag;
import com.epam.reportportal.extension.telegram.template.Keys;
import com.epam.reportportal.extension.telegram.template.Missing;
import com.epam.reportportal.extension.telegram.template.Missing.Kind;
import com.epam.reportportal.extension.telegram.template.Percent;
import com.epam.reportportal.extension.telegram.template.PlainNumber;
import com.epam.reportportal.extension.telegram.template.TestCount;
import com.epam.reportportal.extension.telegram.template.Text;
import com.epam.reportportal.extension.telegram.template.Time;
import com.epam.reportportal.extension.telegram.template.Value;
import com.epam.ta.reportportal.entity.enums.StatusEnum;
import com.epam.ta.reportportal.entity.launch.Launch;
import com.google.common.base.Suppliers;
import java.beans.PropertyDescriptor;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.BeanWrapper;
import org.springframework.beans.BeanWrapperImpl;
import org.springframework.util.ClassUtils;

/**
 * The values of one launch by their keys. The class takes every field, attribute and defect type of the launch, so a new one
 * needs no change here.
 */
final class LaunchFields {

  /**
   * ReportPortal shows this name when the owner of a launch is deleted.
   */
  private static final String DELETED_USER = "deleted_user";
  private static final int MILLISECONDS = 1000;

  private final Map<String, Supplier<Value>> values = new LinkedHashMap<>();
  private final int total;

  /**
   * @param logins finds the login by the user id; called only when the owner is needed
   */
  LaunchFields(ReportedLaunch reported, Function<Long, Optional<String>> logins) {
    Launch launch = reported.launch();
    LaunchStatistics statistics = LaunchStatistics.of(launch);
    total = statistics.getCount(LaunchStatistics.TOTAL);
    put("name", toValue(String.class, launch.getName()));
    put("number", toValue(Long.class, launch.getNumber()));
    put("link", new Text(reported.link()));
    put("status", toValue(StatusEnum.class, launch.getStatus()));
    put("status.icon", new Text(getIcon(launch.getStatus())));
    put("duration", readDuration(launch));
    put("project", toValue(String.class, reported.project()));
    putFields(launch);
    put("approximateDuration", readEstimate(launch));
    values.put("owner", Suppliers.memoize(() -> findOwner(launch, logins)));
    statistics.getCounts().forEach((name, count) -> put(name, new TestCount(count, total)));
    put("passingRate", total == 0 ? new Missing(Kind.PERCENT)
        : new Percent(statistics.getCount(LaunchStatistics.PASSED), total));
    putAttributes(LaunchAttributes.findVisible(launch));
  }

  Collection<String> getKeys() {
    return Collections.unmodifiableSet(values.keySet());
  }

  int getTotal() {
    return total;
  }

  /**
   * @return empty when there is no such key
   */
  Optional<Value> find(String key) {
    String name = LaunchStatistics.toName(key);
    if (values.containsKey(name)) {
      return Optional.of(values.get(name).get());
    }
    if (name.startsWith(Keys.ATTRIBUTE)) {
      return Optional.of(new Missing(Kind.TEXT));
    }
    return LaunchStatistics.mayHave(name) ? Optional.of(new TestCount(0, total)) : Optional.empty();
  }

  private void put(String key, Value value) {
    values.put(key, () -> value);
  }

  /**
   * Adds every simple field that the launch has in the running version of ReportPortal.
   */
  private void putFields(Launch launch) {
    BeanWrapper fields = new BeanWrapperImpl(launch);
    Stream.of(BeanUtils.getPropertyDescriptors(Launch.class))
        .filter(field -> BeanUtils.isSimpleValueType(field.getPropertyType()) && field.getPropertyType() != Class.class)
        .filter(field -> fields.isReadableProperty(field.getName()) && !field.getName().endsWith("Id"))
        .forEach(field -> put(field.getName(), readField(fields, field)));
  }

  private static Value readField(BeanWrapper fields, PropertyDescriptor field) {
    return toValue(field.getPropertyType(), fields.getPropertyValue(field.getName()));
  }

  private static Kind findKind(Class<?> type) {
    if (type == Instant.class) {
      return Kind.TIME;
    }
    return ClassUtils.isAssignable(Number.class, type) ? Kind.NUMBER : Kind.TEXT;
  }

  /**
   * @param type the type of the field; it gives the kind of a missing value
   */
  private static Value toValue(Class<?> type, Object value) {
    return switch (value) {
      case null -> new Missing(findKind(type));
      case Instant moment -> new Time(moment);
      case Boolean isOn -> new Flag(isOn);
      case Number number -> new PlainNumber(number);
      case Enum<?> constant -> new Text(constant.name());
      default -> new Text(value.toString());
    };
  }

  private static Value readDuration(Launch launch) {
    return launch.getStartTime() == null || launch.getEndTime() == null ? new Missing(Kind.NUMBER)
        : new Elapsed(Duration.between(launch.getStartTime(), launch.getEndTime()));
  }

  /**
   * ReportPortal stores the average duration of the last launches in seconds. Zero means that there were none.
   */
  private static Value readEstimate(Launch launch) {
    double seconds = launch.getApproximateDuration();
    return seconds == 0 ? new Missing(Kind.NUMBER) : new Elapsed(Duration.ofMillis(Math.round(seconds * MILLISECONDS)));
  }

  private static Value findOwner(Launch launch, Function<Long, Optional<String>> logins) {
    return launch.getId() == null ? new Missing(Kind.TEXT)
        : new Text(Optional.ofNullable(launch.getUserId()).flatMap(logins).orElse(DELETED_USER));
  }

  private void putAttributes(List<Attribute> attributes) {
    put("attributes", new Text(attributes.stream().map(Attribute::toString).sorted().collect(Collectors.joining("; "))));
    attributes.stream().filter(attribute -> attribute.key() != null)
        .collect(Collectors.groupingBy(Attribute::key, TreeMap::new, Collectors.mapping(Attribute::value,
            Collectors.toList())))
        .forEach((key, all) -> put(Keys.ATTRIBUTE + key, new Text(all.stream().sorted().toList())));
  }

  private static String getIcon(StatusEnum status) {
    return switch (status) {
      case PASSED -> "\u2705";
      case FAILED -> "\u274C";
      case null, default -> "\u26A0\uFE0F";
    };
  }
}
