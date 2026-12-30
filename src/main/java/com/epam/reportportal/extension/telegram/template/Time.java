package com.epam.reportportal.extension.telegram.template;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * A moment. Its format is a pattern of {@link DateTimeFormatter}, optionally followed by a time zone.
 */
public record Time(Instant moment) implements Value {

  /**
   * This letter is also a pattern, which writes the offset. So it is not read as a zone.
   */
  private static final String OFFSET = "Z";

  /**
   * Finds a mistyped zone that would otherwise be read as a pattern: an offset, a region, or an abbreviation such as
   * {@code MSK} (month, fraction of a second, hour). In a real pattern equal letters stand together, or there are signs
   * between them. The possessive quantifier {@code *+} prevents backtracking: without it a long word would take a minute.
   */
  private static final Pattern UNKNOWN_ZONE = Pattern.compile("(?<!\\S)\\(?[+-]\\d|(?<!\\w)[A-Z]([a-z])(?!\\1)[a-z]\\w*+/"
      + "|(?<![a-zA-Z])(?![a-zA-Z]*([a-zA-Z])\\2)(?:[A-Z]{3,}|[a-z]{3,})(?![a-zA-Z])");
  private static final Pattern QUOTED = Pattern.compile("'[^']*'");

  /**
   * The last word of the format may be a zone. Without a pattern the time is written in full, with its offset.
   */
  @Override
  public String write(String format, ValueFormat how) {
    int end = format.lastIndexOf(' ');
    Optional<ZoneId> own = findZone(format.substring(end + 1));
    String pattern = own.isPresent() ? format.substring(0, Math.max(end, 0)) : format;
    ZoneId zone = own.orElse(how.zone());
    if (pattern.isBlank()) {
      return writeIn(zone);
    }
    if (UNKNOWN_ZONE.matcher(QUOTED.matcher(pattern).replaceAll("''")).find()) {
      throw new IllegalArgumentException(format);
    }
    return DateTimeFormatter.ofPattern(pattern, how.language()).withZone(zone).format(moment);
  }

  /**
   * @return the time in full, with its offset
   */
  public String writeIn(ZoneId zone) {
    return ZoneOffset.UTC.equals(zone.getRules().getOffset(moment)) ? moment.toString()
        : DateTimeFormatter.ISO_OFFSET_DATE_TIME.withZone(zone).format(moment);
  }

  private static Optional<ZoneId> findZone(String name) {
    try {
      return OFFSET.equals(name) ? Optional.empty() : Optional.of(ZoneId.of(name));
    } catch (DateTimeException e) {
      return Optional.empty();
    }
  }

  @Override
  public boolean isNothing() {
    return false;
  }
}
