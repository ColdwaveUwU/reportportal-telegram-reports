package com.epam.reportportal.extension.telegram.template;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class MessageStyleTest {

  @Test
  void takesWhatIsRight() {
    MessageStyle style = MessageStyle.of("UTC+3", "pt_BR", "<b>{name}</b>[ {link?}]");
    assertEquals(new MessageStyle(ZoneId.of("UTC+3"), Locale.forLanguageTag("pt-BR"), "<b>{name}</b>[ {link?}]", List.of()),
        style);
  }

  @Test
  void namesWhatIsWrongAndKeepsDefault() {
    MessageStyle style = MessageStyle.of("MSK", "russian", "<b>{name} {path}");
    assertEquals(List.of("there is no time zone \"MSK\"", "there is no language \"russian\"",
        "the line of a failed test: only name and link are known, not \"path\"",
        "the line of a failed test: <b> is not closed"), style.problems());
    assertEquals(MessageStyle.DEFAULT, new MessageStyle(style.zone(), style.language(), style.failureLine(), List.of()));
  }

  @Test
  void refusesLineThatWouldSpoilEveryMessage() {
    Stream.of("{name|dd}", "{name|0}", "x".repeat(1001), "a < {name}", "</b>{name}", "{#name}{name}")
        .forEach(line -> assertEquals(1, MessageStyle.of("", "", line).problems().size(), line));
  }
}
