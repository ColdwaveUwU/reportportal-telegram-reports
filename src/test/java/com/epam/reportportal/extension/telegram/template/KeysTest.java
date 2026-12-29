package com.epam.reportportal.extension.telegram.template;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class KeysTest {

  @Test
  void readsKeyInAnyBracesOfTemplate() {
    for (String braces : List.of("{name}", "${name}", "{ name }", "{name?}", "{name|dd?}",
        "{name?|a=b}", "{#name}", "${/name}")) {
      assertEquals("name", Keys.readInTemplate(braces), braces);
    }
  }

  /**
   * These signs have no meaning in a condition, so they are a mistake there.
   */
  @Test
  void readsOnlyKeyInCondition() {
    assertEquals("name", Keys.readInCondition("${ name }"));
    assertEquals("#name?", Keys.readInCondition("{#name?}"));
  }
}
