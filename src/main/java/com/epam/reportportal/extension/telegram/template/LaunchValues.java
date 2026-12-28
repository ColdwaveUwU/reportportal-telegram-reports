package com.epam.reportportal.extension.telegram.template;

import com.epam.reportportal.extension.telegram.comparison.LaunchComparison;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison.FailedTest;
import com.epam.reportportal.extension.telegram.model.enums.template.StatisticTemplateProperty;
import com.epam.reportportal.extension.telegram.utils.MemoizingSupplier;
import com.epam.reportportal.extension.telegram.utils.TelegramHtml;
import com.epam.ta.reportportal.entity.ItemAttribute;
import com.epam.ta.reportportal.entity.enums.StatusEnum;
import com.epam.ta.reportportal.entity.launch.Launch;
import com.epam.ta.reportportal.entity.statistics.Statistics;
import java.beans.PropertyDescriptor;
import java.time.Duration;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.BeanWrapper;
import org.springframework.beans.BeanWrapperImpl;

/**
 * The values of a launch for a message template and for a condition, by the names ReportPortal itself gives them:
 * <ul>
 * <li>the fields of a launch in the API: {@code name}, {@code number}, {@code status}, {@code endTime}, {@code owner};</li>
 * <li>the statistics as filters and widgets name them: {@code statistics$executions$failed},
 * {@code statistics$defects$product_bug$total}, {@code statistics$defects$product_bug$pb001}; the path of the API with
 * dots, {@code statistics.executions.failed}, is the same;</li>
 * <li>the attributes by their keys: {@code attributes.branch};</li>
 * <li>all of these of the launch it is compared with: {@code previous.number}, {@code previous.passingRate}.</li>
 * </ul>
 * They are taken as they come, so a new field, attribute or defect type needs no change here. The plugin adds what a
 * launch does not have: {@code link}, {@code project}, {@code status.icon}, {@code duration}, {@code passingRate},
 * {@code newFailures}, {@code newFailures.list} and {@code fixed}.
 */
public final class LaunchValues {

  private static final String ATTRIBUTE = "attributes.";
  private static final String STATISTICS = "statistics.";
  private static final String PREVIOUS = "previous.";
  private static final String COUNTS = "statistics$";
  private static final Pattern DEFECT_TYPE = Pattern.compile(
      "statistics\\$defects\\$(product_bug|automation_bug|system_issue|no_defect|to_investigate)\\$\\w+");

  /**
   * ReportPortal keeps a count only after there was such a test, so a launch may lack any of them.
   */
  private static final Set<String> EXECUTIONS = Stream.of(StatusEnum.values()).map(StatusEnum::getExecutionCounterField)
      .filter(StringUtils::isNotEmpty).map("statistics$executions$"::concat).collect(Collectors.toSet());

  private static final String NEW_FAILURES = "newFailures";
  static final String NEW_FAILURES_LIST = "newFailures.list";
  private static final String FIXED = "fixed";
  private static final List<String> CHANGES = List.of(NEW_FAILURES, NEW_FAILURES_LIST, FIXED);

  /**
   * What ReportPortal gives for the owner of a launch who is no more.
   */
  private static final String DELETED_USER = "deleted_user";

  private static final int MISSPELLED_LETTERS = 3;

  private final Map<String, Object> values = new LinkedHashMap<>();
  private final Map<String, List<String>> attributeValues = new TreeMap<>();
  private final Set<String> problems = new LinkedHashSet<>();
  private final String projectName;
  private final String launchLink;
  private final Supplier<Optional<LaunchComparison>> comparison;
  private final Function<Long, Optional<String>> logins;
  private final MessageStyle style;
  private LaunchValues previous;
  private boolean isComparisonFailed;

  /**
   * @param comparison compares the launch with the previous one; asked once, and only when a value of it is. It throws
   *                   when the launch could not be compared, and is empty when there is nothing to compare it with
   * @param logins     finds the login of a user by the id; asked only when the owner is
   */
  public LaunchValues(String projectName, Launch launch, String launchLink,
      Supplier<Optional<LaunchComparison>> comparison, Function<Long, Optional<String>> logins, MessageStyle style) {
    this.projectName = projectName;
    this.launchLink = StringUtils.defaultString(launchLink);
    this.comparison = comparison;
    this.logins = logins;
    this.style = style;
    put("name", launch.getName());
    put("number", launch.getNumber());
    put("link", this.launchLink);
    put("status", launch.getStatus());
    put("status.icon", getIcon(launch.getStatus()));
    put("duration", launch.getStartTime() == null || launch.getEndTime() == null ? null
        : Duration.between(launch.getStartTime(), launch.getEndTime()));
    put("project", projectName);
    putFields(launch);
    put("approximateDuration", readEstimate(launch));
    put("owner", launch.getId() == null ? null : new MemoizingSupplier<>(() -> findOwner(launch)));
    putStatistics(Stream.ofNullable(launch.getStatistics()).flatMap(Set::stream).toList());
    putAttributes(Stream.ofNullable(launch.getAttributes()).flatMap(Set::stream)
        .filter(attribute -> !Boolean.TRUE.equals(attribute.isSystem())).toList());
  }

  /**
   * @return the value, an empty text when the launch has none; null when there is no such key
   */
  public Object get(String key) {
    if (key.startsWith(PREVIOUS)) {
      String name = key.substring(PREVIOUS.length());
      if (CHANGES.contains(name) || name.startsWith(PREVIOUS)) {
        return null;
      }
      compare();
      Object value = previous == null ? null : previous.get(name);
      if (value != null || get(name) == null) {
        return value;
      }
      return previous != null && toName(name).startsWith(COUNTS) ? 0 : "";
    }
    if (CHANGES.contains(key)) {
      compare();
    }
    String name = toName(key);
    Object value = values.get(name);
    if (value != null) {
      return value instanceof Supplier<?> found ? found.get() : value;
    }
    if (name.startsWith(ATTRIBUTE)) {
      return "";
    }
    return EXECUTIONS.contains(name) || DEFECT_TYPE.matcher(name).matches() ? 0 : null;
  }

  private static String toName(String key) {
    return key.startsWith(STATISTICS) ? key.replace('.', '$') : key;
  }

  /**
   * @throws IllegalArgumentException when there is no such key; the message names a similar one
   */
  public Object getKnown(String key) {
    Object value = get(key);
    if (value == null) {
      throw new IllegalArgumentException("there is no value \"" + key + "\""
          + findSimilar(key).map(similar -> ", did you mean \"" + similar + "\"?").orElse(""));
    }
    return value;
  }

  /**
   * @return every value of an attribute, since a launch may have several of one key; empty for any other key
   */
  public List<String> getAttributeValues(String key) {
    if (key.startsWith(PREVIOUS)) {
      compare();
      return previous == null ? List.of() : previous.getAttributeValues(key.substring(PREVIOUS.length()));
    }
    return attributeValues.getOrDefault(key, List.of());
  }

  /**
   * Tells whether the value is empty only because the launch could not be compared with the previous one.
   */
  public boolean isLost(String key) {
    return isComparisonFailed && (CHANGES.contains(key) || key.startsWith(PREVIOUS));
  }

  /**
   * Writes a value for a message, a list with no more tests than a message has letters. A format that does not suit the
   * value is named among the problems and is left out.
   *
   * @param format see {@link ValueFormat}; may be empty
   * @return Telegram HTML, null when there is no such key
   */
  public String write(String key, String format) {
    return write(key, format, TelegramHtml.LENGTH_LIMIT, Integer.MAX_VALUE);
  }

  /**
   * @param tests   how many tests a list has at most, whatever the format asks for
   * @param letters how many letters a text has at most, whatever the format asks for
   */
  String write(String key, String format, int tests, int letters) {
    Object value = get(key);
    if (value == null) {
      return null;
    }
    ValueFormat writer = new ValueFormat(style.zone(), style.language(), tests, letters);
    try {
      return writer.write(value, format);
    } catch (RuntimeException e) {
      problems.add("\"" + format + "\" is no format for \"" + key + "\"");
      return writer.write(value, "");
    }
  }

  /**
   * What was wrong with the formats of the values written so far.
   */
  public Collection<String> getProblems() {
    return problems;
  }

  /**
   * All the values as plain text by their keys, for the author of a template to choose from.
   */
  public Map<String, String> toPlainText() {
    compare();
    Map<String, String> texts = new LinkedHashMap<>();
    values.keySet().forEach(key -> texts.put(key, TelegramHtml.toPlainText(write(key, ""))));
    Set<String> names = previous == null ? values.keySet() : previous.values.keySet();
    names.stream().filter(name -> !CHANGES.contains(name)).map(PREVIOUS::concat)
        .forEach(key -> texts.put(key, TelegramHtml.toPlainText(write(key, ""))));
    return texts;
  }

  /**
   * Guesses the key meant by an unknown one: by a part of it, such as {@code product_bug}, or by a similar spelling.
   */
  private Optional<String> findSimilar(String key) {
    if (key.startsWith(PREVIOUS)) {
      return findSimilar(key.substring(PREVIOUS.length()))
          .map(similar -> CHANGES.contains(similar) || similar.startsWith(PREVIOUS) ? similar : PREVIOUS + similar);
    }
    return findClosest(key).or(() -> findClosest(key.substring(StringUtils.lastIndexOfAny(key, ".", "$", ":") + 1)));
  }

  private Optional<String> findClosest(String key) {
    int limit = Math.min(MISSPELLED_LETTERS, (key.length() + 1) / 2);
    return Stream.concat(values.keySet().stream(), CHANGES.stream())
        .min(Comparator.comparingInt(known -> getDistance(known, key)))
        .filter(known -> getDistance(known, key) <= limit);
  }

  /**
   * How many letters a key differs in from the part of a known one that is most like it.
   */
  private static int getDistance(String known, String key) {
    List<String> words = List.of(known.toLowerCase(Locale.ROOT).split("[.$]"));
    String wanted = key.toLowerCase(Locale.ROOT).replaceAll("[$:]", ".");
    int count = Math.min(words.size(), StringUtils.countMatches(wanted, '.') + 1);
    return IntStream.rangeClosed(0, words.size() - count)
        .map(start -> StringUtils.getLevenshteinDistance(String.join(".", words.subList(start, start + count)), wanted))
        .min().orElseThrow();
  }

  private void put(String key, Object value) {
    values.put(key, value instanceof Enum<?> constant ? constant.name() : value == null ? "" : value);
  }

  /**
   * Puts the fields of a launch that are plain values, whichever the running version of ReportPortal has.
   */
  private void putFields(Launch launch) {
    BeanWrapper fields = new BeanWrapperImpl(launch);
    Stream.of(BeanUtils.getPropertyDescriptors(Launch.class))
        .filter(field -> BeanUtils.isSimpleValueType(field.getPropertyType()) && field.getPropertyType() != Class.class)
        .map(PropertyDescriptor::getName).filter(name -> fields.isReadableProperty(name) && !name.endsWith("Id"))
        .forEach(name -> put(name, fields.getPropertyValue(name)));
  }

  /**
   * ReportPortal keeps the average duration of the last launches in seconds, and zero when there were none.
   */
  private static Duration readEstimate(Launch launch) {
    double seconds = launch.getApproximateDuration();
    return seconds == 0 ? null : Duration.ofMillis(Math.round(seconds * 1000));
  }

  private String findOwner(Launch launch) {
    return Optional.ofNullable(launch.getUserId()).flatMap(logins).orElse(DELETED_USER);
  }

  private void putStatistics(List<Statistics> statistics) {
    Map<String, Integer> counts = new LinkedHashMap<>();
    Stream.of(StatisticTemplateProperty.values()).forEach(field -> counts.put(field.getName(), 0));
    statistics.stream().sorted(Comparator.comparing(field -> field.getStatisticsField().getName()))
        .forEach(field -> counts.put(field.getStatisticsField().getName(), field.getCounter()));
    counts.forEach(this::put);
    int total = counts.get(StatisticTemplateProperty.STATISTIC_EXECUTION_TOTAL.getName());
    int passed = counts.get(StatisticTemplateProperty.STATISTIC_EXECUTION_PASSED.getName());
    put("passingRate", total == 0 ? null : new Percent(passed, total));
  }

  private void putAttributes(List<ItemAttribute> attributes) {
    put("attributes", attributes.stream().map(attribute -> attribute.getKey() == null ? attribute.getValue()
        : attribute.getKey() + ":" + attribute.getValue()).sorted().collect(Collectors.joining("; ")));
    attributes.stream().filter(attribute -> attribute.getKey() != null).sorted(Comparator.comparing(ItemAttribute::getValue))
        .forEach(attribute -> attributeValues.computeIfAbsent(ATTRIBUTE + attribute.getKey(), key -> new ArrayList<>())
            .add(attribute.getValue()));
    attributeValues.forEach((key, all) -> put(key, String.join(", ", all)));
  }

  private void compare() {
    if (values.containsKey(FIXED)) {
      return;
    }
    CHANGES.forEach(key -> put(key, ""));
    Optional<LaunchComparison> compared;
    try {
      compared = comparison.get();
    } catch (RuntimeException e) {
      isComparisonFailed = true;
      return;
    }
    compared.ifPresent(found -> {
      put(NEW_FAILURES, found.newFailed().size());
      put(NEW_FAILURES_LIST, describe(found.newFailed()));
      put(FIXED, found.fixed());
      String link = launchLink.isEmpty() ? ""
          : StringUtils.substringBeforeLast(launchLink, "/") + "/" + found.previous().getId();
      previous = new LaunchValues(projectName, found.previous(), link, Optional::empty, logins, style);
    });
  }

  /**
   * Only the lines that are shown are written: there may be thousands of others.
   */
  private List<String> describe(List<FailedTest> tests) {
    List<String> links = tests.stream().map(test -> launchLink.isEmpty() ? ""
        : launchLink + "/" + test.path().replace('.', '/') + "/log").toList();
    String[] lines = new String[tests.size()];
    return new AbstractList<>() {
      @Override
      public String get(int index) {
        if (lines[index] == null) {
          lines[index] = style.writeFailure(StringUtils.defaultString(tests.get(index).name()), links.get(index));
        }
        return lines[index];
      }

      @Override
      public int size() {
        return tests.size();
      }
    };
  }

  private static String getIcon(StatusEnum status) {
    if (status == StatusEnum.PASSED) {
      return "\u2705";
    }
    return status == StatusEnum.FAILED ? "\u274C" : "\u26A0\uFE0F";
  }
}
