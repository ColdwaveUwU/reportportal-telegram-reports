package com.epam.reportportal.extension.telegram.template;

import java.util.List;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import org.apache.commons.lang3.StringUtils;

/**
 * The syntax of the keys in templates and conditions.
 */
public final class Keys {

  /**
   * The prefix of the values of the previous launch.
   */
  public static final String PREVIOUS = "previous.";
  public static final String ATTRIBUTE = "attributes.";

  /**
   * A key in a condition. The braces contain only the key.
   */
  public static final Pattern IN_CONDITION = Pattern.compile("\\$?\\{[^{}]+}");

  /**
   * The key of an attribute may have any characters. The possessive quantifiers {@code ++} and {@code *+} prevent
   * backtracking: without them a long row of spaces would take minutes.
   */
  private static final String KEY = " *+((?:previous\\.)?attributes\\.[^{}|\\n ?]++(?:[ ?]++[^{}|\\n ?]++)*+"
      + "|[\\p{L}_][\\w$.:-]*+) *+";
  private static final String FORMAT = "(\\|[^{}\\n]*)?";

  /**
   * A value in a template. The groups are: the opening brace with the key, the key, {@code ?}, the format with its
   * {@code |}.
   */
  static final Pattern VALUE = Pattern.compile("(\\$?\\{" + KEY + ")(\\??)" + FORMAT + "}");

  /**
   * A tag of a section in a template. The groups are {@code #} or {@code /}, and the key.
   */
  static final Pattern TAG = Pattern.compile("\\$?\\{([#/])" + KEY + "}");
  private static final Pattern ANY_BRACES = Pattern.compile("\\$\\{[^{}]*}|\\{ *+[#/]? *+[\\p{L}_][^{}\\n]*}");

  private Keys() {
  }

  /**
   * @return everything in braces that looks like a value or a tag, without repeats
   */
  static List<String> findBraces(String text) {
    return ANY_BRACES.matcher(text).results().map(MatchResult::group).distinct().toList();
  }

  /**
   * @param braces any braces of a template
   */
  public static String readInTemplate(String braces) {
    return StringUtils.strip(StringUtils.substringBefore(braces, "|"), "${}#/? ");
  }

  /**
   * @param braces a match of {@link #IN_CONDITION}
   */
  public static String readInCondition(String braces) {
    return StringUtils.strip(braces, "${} ");
  }
}
