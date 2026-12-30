package com.epam.reportportal.extension.telegram.template;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds everything in a message that Telegram would refuse.
 */
public final class HtmlProblems {

  public static final String EMPTY = "the message is empty";

  private static final Set<String> TAGS = Set.of("b", "strong", "i", "em", "u", "ins", "s", "strike", "del", "a", "code",
      "pre", "blockquote", "tg-spoiler", "tg-emoji", "tg-time");
  private static final Pattern SPOILER = Pattern.compile("</span>|<span\\s+class=[\"']?tg-spoiler[\"']?\\s*>",
      Pattern.CASE_INSENSITIVE);

  private HtmlProblems() {
  }

  /**
   * @return explanations: an unknown tag, tags closed in a wrong order, a bare {@code <}, no text, or a text over the limit
   */
  public static List<String> find(String message) {
    List<String> problems = findInTags(message);
    if (TelegramHtml.removeTags(message).contains("<")) {
      problems.add("a bare < (write &lt;)");
    }
    findInText(message).ifPresent(problems::add);
    return problems;
  }

  private static List<String> findInTags(String message) {
    List<String> problems = new ArrayList<>();
    Deque<String> open = new ArrayDeque<>();
    Matcher tag = TelegramHtml.matchTags(message);
    while (tag.find()) {
      String name = tag.group(2).toLowerCase(Locale.ROOT);
      if (!TAGS.contains(name) && !SPOILER.matcher(tag.group()).matches()) {
        problems.add("unsupported tag " + tag.group());
      } else if (tag.group(1).isEmpty()) {
        open.push(name);
      } else if (!name.equals(open.poll())) {
        problems.add("unexpected " + tag.group());
      }
    }
    open.forEach(name -> problems.add("<" + name + "> is not closed"));
    return problems;
  }

  private static Optional<String> findInText(String message) {
    if (TelegramHtml.isEmpty(message)) {
      return Optional.of(EMPTY);
    }
    if (TelegramHtml.toPlainText(message).length() > TelegramHtml.LENGTH_LIMIT) {
      return Optional.of("longer than " + TelegramHtml.LENGTH_LIMIT + " characters");
    }
    return TelegramHtml.getSize(message) > TelegramHtml.SIZE_LIMIT
        ? Optional.of("longer than " + TelegramHtml.SIZE_LIMIT + " bytes with the tags and the links") : Optional.empty();
  }
}
