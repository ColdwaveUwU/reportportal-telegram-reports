package com.epam.reportportal.extension.telegram.condition;

import java.util.Comparator;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Splits a text into tokens and skips the spaces between them.
 */
final class Tokens {

  private final String text;
  private int position;

  Tokens(String text) {
    this.text = text.strip();
  }

  /**
   * @return the next token when it matches the pattern; the text then moves past it
   */
  Optional<String> take(Pattern part) {
    Matcher next = part.matcher(text).region(position, text.length());
    if (!next.lookingAt()) {
      return Optional.empty();
    }
    position = next.end();
    while (!isEnd() && Character.isWhitespace(text.charAt(position))) {
      position++;
    }
    return Optional.of(next.group());
  }

  /**
   * Makes one pattern of several signs. A longer sign goes before a shorter one, otherwise {@code <=} would be read as
   * {@code <}.
   */
  static Pattern anyOf(Stream<String> signs) {
    return Pattern.compile(signs.sorted(Comparator.comparingInt(String::length).reversed()).map(Pattern::quote)
        .collect(Collectors.joining("|")));
  }

  boolean isEnd() {
    return position == text.length();
  }

  /**
   * @return the text that is not read yet
   */
  String getRest() {
    return text.substring(position);
  }
}
