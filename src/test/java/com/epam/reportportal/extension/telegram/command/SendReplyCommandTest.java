package com.epam.reportportal.extension.telegram.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.rules.exception.ReportPortalException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SendReplyCommandTest extends SendingFixture {

  @Test
  void namesRuleWhoseReplyTelegramRefuses() {
    settings.put("triage", true);
    refusal = "chat not found";
    assertEquals(Map.of("sent", List.of(), "failed", Map.of("desktop", "Telegram answered 400 chat not found")),
        reply(Map.of("launchId", 5)));
  }

  @Test
  void repliesToMessageOfRuleWithTriage() {
    settings.putAll(Map.of("triage", true, "triageText", "/check {link}", "triageReply", "done {name}"));
    Map<String, Object> done = Map.of("launchId", 5, "launchLink", "https://rp.example/5");

    assertEquals(Map.of("sent", List.of("desktop"), "failed", Map.of()), reply(done));
    send(Map.of("launchId", 5, "launchLink", "https://rp.example/5"));
    reply(done);
    reply(Map.of("launchId", 5, "ruleId", 1, "text", "<b>2 new bugs</b> in {name}"));

    assertEquals(List.of("key 1: done Desktop", "key 1: rule of Desktop\n\n<code>/check https://rp.example/5</code>",
        "key 1: done Desktop - in reply to 102", "key 1: <b>2 new bugs</b> in Desktop - in reply to 102"), sent);
  }

  @Test
  void repliesOnlyWhereTriageIsOn() {
    settings.put("triageText", "/check");
    Map<String, Map<String, Object>> refusals = Map.of(
        "No enabled Telegram rule of the project with Triage on fits the launch", Map.of("launchId", 5),
        "The project has no Telegram rule 1 with Triage on", Map.of("launchId", 5, "ruleId", 1),
        "The project has no Telegram rule 99", Map.of("launchId", 5, "ruleId", 99));
    refusals.forEach((reason, request) -> {
      String told = assertThrows(ReportPortalException.class, () -> reply(request)).getMessage();
      assertTrue(told.contains(reason), told);
    });
    assertEquals(List.of(), sent);
  }
}
