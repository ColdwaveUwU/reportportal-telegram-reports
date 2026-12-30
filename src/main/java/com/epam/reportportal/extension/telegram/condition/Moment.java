package com.epam.reportportal.extension.telegram.condition;

import com.epam.reportportal.extension.telegram.condition.Quantity.Kind;
import com.epam.reportportal.extension.telegram.template.MistakeException;
import com.epam.reportportal.extension.telegram.template.Time;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.commons.lang3.StringUtils;

/**
 * A time of the launch in a condition.
 *
 * @param moment empty when the launch does not have it
 * @param zone   the time zone of the rule, for a written time without an offset
 */
record Moment(Optional<Instant> moment, ZoneId zone) implements Operand {

  private static final Pattern WRITTEN = Pattern.compile(
      "(\\d{4})(-\\d\\d)?(-\\d\\d)?(?:[Tt ](\\d\\d)(:\\d\\d)?(:\\d\\d)?(\\.\\d{1,9})?([Zz]|[+-]\\d\\d:\\d\\d)?)?");
  /**
   * What stands in place of the parts that are not written, and the length of the period when a part is the last one.
   */
  private static final List<String> FIRST = List.of("", "-01", "-01", "00", ":00", ":00");
  private static final List<ChronoUnit> UNITS = List.of(ChronoUnit.YEARS, ChronoUnit.MONTHS, ChronoUnit.DAYS,
      ChronoUnit.HOURS, ChronoUnit.MINUTES, ChronoUnit.SECONDS);
  private static final int DAY = 3;
  private static final int FRACTION = 7;
  private static final int OFFSET = 8;
  private static final String ANY = "*";

  /**
   * A time as it is written: from a year to a second, or an exact moment. For the signs of order it is its beginning.
   *
   * @param unit the length of the period, a nanosecond for an exact moment
   */
  private record Period(LocalDateTime begin, ZoneId zone, ChronoUnit unit) {

    private boolean isMetBy(Sign sign, Instant moment) {
      return switch (sign) {
        case EQUAL -> has(moment);
        case NOT_EQUAL -> !has(moment);
        case LESS, AT_MOST, MORE, AT_LEAST -> sign.isMetBy(round(moment).compareTo(begin.atZone(zone).toInstant()));
      };
    }

    /**
     * Compares what the clocks show, so a day is whole and an hour is itself also when the clocks change.
     */
    private boolean has(Instant moment) {
      LocalDateTime time = LocalDateTime.ofInstant(moment, zone);
      return !time.isBefore(begin) && time.isBefore(begin.plus(1, unit));
    }

    /**
     * A message shows whole seconds, and such a time is not later than the one it is copied from.
     */
    private Instant round(Instant moment) {
      return unit == ChronoUnit.NANOS ? moment : moment.truncatedTo(ChronoUnit.SECONDS);
    }
  }

  @Override
  public String text() {
    return moment.map(time -> new Time(time).writeIn(zone)).orElse("");
  }

  @Override
  public boolean isWritten() {
    return false;
  }

  /**
   * A time is no number, so no comparison with a number is met.
   */
  @Override
  public Quantity toNumber() {
    return Quantity.ofNothing(Kind.PURE);
  }

  @Override
  public Quantity toNumberBeside(Operand other) {
    return toNumber();
  }

  @Override
  public Optional<Texts> toTexts() {
    return Optional.of(Texts.ofLaunch(text()));
  }

  /**
   * A written text with a star is compared as a text, and so are an empty one and an attribute. A time the launch does not
   * have is compared as an empty text, but a mistake in the written one is found all the same.
   *
   * @return empty when the other operand has to be compared as a text
   * @throws MistakeException when the condition has something else in place of a time
   */
  Optional<Boolean> compare(Sign sign, Operand other) {
    if (other instanceof Moment another) {
      return moment.flatMap(own -> another.moment.map(time -> sign.isMetBy(own.compareTo(time))));
    }
    if (!other.isWritten() || other.text().isBlank() || other.text().contains(ANY)) {
      return Optional.empty();
    }
    Matcher written = WRITTEN.matcher(other.text().strip());
    if (!written.matches()) {
      throw noTime(other);
    }
    try {
      Period period = read(written);
      return moment.map(time -> period.isMetBy(sign, time));
    } catch (DateTimeException e) {
      throw noTime(other);
    }
  }

  /**
   * @throws DateTimeException when there is no such time, or a part is missing before another one
   */
  private Period read(Matcher written) {
    StringBuilder text = new StringBuilder();
    int last = 0;
    for (int part = 0; part < UNITS.size(); part++) {
      String given = written.group(part + 1);
      if (given != null && part > last + 1) {
        throw new DateTimeException("a part is missing");
      }
      last = given == null ? last : part;
      text.append(part == DAY ? "T" : "").append(Objects.requireNonNullElse(given, FIRST.get(part)));
    }
    String fraction = written.group(FRACTION);
    if (fraction != null && last != UNITS.size() - 1) {
      throw new DateTimeException("a fraction without seconds");
    }
    LocalDateTime time = LocalDateTime.parse(text + StringUtils.defaultString(fraction));
    String offset = written.group(OFFSET);
    ZoneId own = offset == null ? zone : ZoneId.of(offset.toUpperCase(Locale.ROOT));
    return new Period(time, own, fraction == null ? UNITS.get(last) : ChronoUnit.NANOS);
  }

  private static MistakeException noTime(Operand written) {
    return new MistakeException(Texts.quote(written.text()) + " is no time; write it as 2026-12-24 or 2026-12-24T22:00");
  }
}
