package com.epam.reportportal.extension.telegram.launch;

import com.epam.reportportal.extension.telegram.comparison.LaunchComparison;
import com.epam.reportportal.extension.telegram.template.Keys;
import com.epam.reportportal.extension.telegram.template.MessageStyle;
import com.epam.reportportal.extension.telegram.template.Missing;
import com.epam.reportportal.extension.telegram.template.MistakeException;
import com.epam.reportportal.extension.telegram.template.TestCount;
import com.epam.reportportal.extension.telegram.template.Value;
import com.google.common.base.Suppliers;
import java.util.Collection;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * Finds the values of a launch by their keys, for templates and conditions. The keys are the names ReportPortal uses:
 * <ul>
 * <li>the fields of a launch in the API: {@code name}, {@code number}, {@code status}, {@code endTime}, {@code owner};</li>
 * <li>the statistics, as filters and widgets name them: {@code statistics$executions$failed},
 * {@code statistics$defects$product_bug$total}, {@code statistics$defects$product_bug$pb001}. The API path with dots,
 * {@code statistics.executions.failed}, works too;</li>
 * <li>the attributes: {@code attributes.branch};</li>
 * <li>the same values of the previous launch: {@code previous.number}, {@code previous.passingRate}.</li>
 * </ul>
 *
 * The plugin adds {@code link}, {@code project}, {@code status.icon}, {@code duration}, {@code passingRate},
 * {@code newFailures}, {@code newFailures.list} and {@code fixed}.
 */
public final class LaunchValues {

  public static final String NEW_FAILURES_LIST = ComparedValue.NEW_FAILURES_LIST.getKey();

  private final ReportedLaunch reported;
  private final Function<Long, Optional<String>> logins;
  private final MessageStyle style;
  private final LaunchFields launch;
  private final Supplier<LaunchChanges> changes;
  private final WorkLimit work = new WorkLimit();

  /**
   * @param comparison compares the launch with the previous one. It is called once, and only when a value of the comparison
   *                   is needed. It returns empty when there is no previous launch, and throws when the comparison fails
   * @param logins     finds the login by the user id; called only when the owner is needed
   * @param style      how to write the values
   */
  public LaunchValues(ReportedLaunch reported, Supplier<Optional<LaunchComparison>> comparison,
      Function<Long, Optional<String>> logins, MessageStyle style) {
    this.reported = reported;
    this.logins = logins;
    this.style = style;
    this.launch = new LaunchFields(reported, logins);
    this.changes = Suppliers.memoize(() -> compare(comparison));
  }

  private LaunchChanges compare(Supplier<Optional<LaunchComparison>> comparison) {
    Optional<LaunchComparison> found;
    try {
      found = comparison.get();
    } catch (RuntimeException e) {
      return LaunchChanges.ofNothing(true);
    }
    return found.map(compared -> LaunchChanges.of(compared, launch.getTotal(),
        new FailureLines(compared.newFailed(), reported, style, work),
        new LaunchFields(reported.replace(compared.previous()), logins))).orElseGet(() -> LaunchChanges.ofNothing(false));
  }

  public MessageStyle getStyle() {
    return style;
  }

  /**
   * Finds a value for a place of a template.
   *
   * @throws MistakeException when the template takes too much time
   */
  Optional<Value> findInTime(String key) {
    work.check();
    return find(key);
  }

  /**
   * @return the value, or {@link Missing} when the launch does not have it; empty when there is no such key
   */
  public Optional<Value> find(String key) {
    if (ComparedValue.KEYS.contains(key)) {
      return Optional.of(changes.get().values().get(key));
    }
    return key.startsWith(Keys.PREVIOUS) ? findPrevious(key.substring(Keys.PREVIOUS.length())) : launch.find(key);
  }

  /**
   * When only the current launch has a key, this is a number of tests. The previous launch had no such tests, so its number
   * is zero.
   */
  private Optional<Value> findPrevious(String key) {
    if (ComparedValue.KEYS.contains(key) || key.startsWith(Keys.PREVIOUS)) {
      return Optional.empty();
    }
    return changes.get().previous()
        .map(previous -> previous.find(key).or(() -> launch.find(key).map(count -> new TestCount(0, previous.getTotal()))))
        .orElseGet(() -> launch.find(key).map(Missing::like));
  }

  /**
   * @throws MistakeException when there is no such key; the message suggests a similar one
   */
  public Value getKnown(String key) {
    work.check();
    return find(key).orElseThrow(() -> new MistakeException("there is no value " + MistakeException.quote(key)
        + SimilarKeys.find(key, getOwnKeys().toList()).map(similar -> ", did you mean \"" + similar + "\"?").orElse("")));
  }

  /**
   * Tells whether the value is missing because the comparison with the previous launch has failed.
   */
  public boolean isLost(String key) {
    return (ComparedValue.KEYS.contains(key) || key.startsWith(Keys.PREVIOUS)) && changes.get().isFailed();
  }

  /**
   * @return the keys of the current launch, then the keys of the previous one
   */
  Stream<String> getKeys() {
    Collection<String> previous = changes.get().previous().orElse(launch).getKeys();
    return Stream.concat(getOwnKeys(), previous.stream().map(Keys.PREVIOUS::concat));
  }

  private Stream<String> getOwnKeys() {
    return Stream.concat(launch.getKeys().stream(), ComparedValue.KEYS.stream());
  }
}
