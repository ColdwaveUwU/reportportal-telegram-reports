package com.epam.reportportal.extension.telegram.launch;

import com.epam.reportportal.extension.telegram.template.Keys;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
    String wanted = key.toLowerCase(Locale.ROOT).replaceAll("[$:]", ".");
    int words = StringUtils.countMatches(wanted, '.') + 1;
    return known.stream().map(one -> Map.entry(one, getDistance(one, wanted, words, limit)))
        .filter(one -> one.getValue() <= limit).min(Map.Entry.comparingByValue()).map(Map.Entry::getKey);
  }

  /**
   * Counts the misspelled letters between the key and the most similar part of a known key. Does not count further than the
   * limit: the exact distance between two long keys takes seconds.
   *
   * @param size the number of words in the key
   * @return any number above the limit when there are more misspelled letters
   */
  private static int getDistance(String known, String wanted, int size, int limit) {
    List<String> words = List.of(known.toLowerCase(Locale.ROOT).split("[.$]"));
    int count = Math.min(words.size(), size);
    return IntStream.rangeClosed(0, words.size() - count)
        .mapToObj(start -> String.join(".", words.subList(start, start + count)))
        .mapToInt(part -> StringUtils.getLevenshteinDistance(part, wanted, limit))
        .filter(distance -> distance >= 0).min().orElse(Integer.MAX_VALUE);
  }
}
