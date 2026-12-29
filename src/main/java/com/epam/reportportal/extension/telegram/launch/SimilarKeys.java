package com.epam.reportportal.extension.telegram.launch;

import com.epam.reportportal.extension.telegram.template.Keys;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.IntStream;
import org.apache.commons.lang3.StringUtils;

/**
 * Suggests a known key instead of an unknown one. It looks for a part of a key, such as {@code product_bug}, and for a
 * misspelled key.
 */
final class SimilarKeys {

  private static final int MISSPELLED_LETTERS = 3;

  private SimilarKeys() {
  }

  /**
   * @param known the keys to choose from; of equally similar keys the first one wins
   */
  static Optional<String> find(String key, Collection<String> known) {
    if (key.startsWith(Keys.PREVIOUS)) {
      return find(key.substring(Keys.PREVIOUS.length()), known).map(similar ->
          ComparedValue.KEYS.contains(similar) || similar.startsWith(Keys.PREVIOUS) ? similar : Keys.PREVIOUS + similar);
    }
    return findClosest(key, known)
        .or(() -> findClosest(key.substring(StringUtils.lastIndexOfAny(key, ".", "$", ":") + 1), known));
  }

  private static Optional<String> findClosest(String key, Collection<String> known) {
    int limit = Math.min(MISSPELLED_LETTERS, (key.length() + 1) / 2);
    return known.stream().min(Comparator.comparingInt(one -> getDistance(one, key)))
        .filter(one -> getDistance(one, key) <= limit);
  }

  /**
   * Counts the misspelled letters between the key and the most similar part of a known key.
   */
  private static int getDistance(String known, String key) {
    List<String> words = List.of(known.toLowerCase(Locale.ROOT).split("[.$]"));
    String wanted = key.toLowerCase(Locale.ROOT).replaceAll("[$:]", ".");
    int count = Math.min(words.size(), StringUtils.countMatches(wanted, '.') + 1);
    return IntStream.rangeClosed(0, words.size() - count)
        .map(start -> StringUtils.getLevenshteinDistance(String.join(".", words.subList(start, start + count)), wanted))
        .min().orElseThrow();
  }
}
