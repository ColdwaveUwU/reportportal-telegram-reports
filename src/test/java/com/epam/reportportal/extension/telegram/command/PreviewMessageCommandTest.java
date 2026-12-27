package com.epam.reportportal.extension.telegram.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.binary.MessageTemplateStore;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison;
import com.epam.reportportal.extension.telegram.event.launch.resolver.AttachmentResolver;
import com.epam.reportportal.extension.telegram.factory.PropertyCollectorFactory;
import com.epam.reportportal.rules.exception.ReportPortalException;
import com.epam.ta.reportportal.entity.ItemAttribute;
import com.epam.ta.reportportal.entity.launch.Launch;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

class PreviewMessageCommandTest {

  private Supplier<Optional<LaunchComparison>> comparison = Optional::empty;
  private final PreviewMessageCommand command = new PreviewMessageCommand(
      id -> id == 5 ? Optional.of(launch()) : Optional.empty(),
      () -> new AttachmentResolver(new MessageTemplateStore("src/main/resources"), new PropertyCollectorFactory(),
          launchId -> comparison.get()));

  @Test
  void buildsMessageOfTemplate() {
    Map<String, Object> result = preview(5, "<b>${LAUNCH_NAME}</b> in ${PROJECT_NAME}", 1L);

    assertEquals("<b>Desktop &lt;1&gt;</b> in docsserver", result.get("message"));
    assertEquals(25, result.get("length"));
    assertEquals(List.of(), result.get("problems"));
  }

  @Test
  void showsDefaultMessageForEmptyTemplate() {
    assertTrue(((String) preview("5", null, 1L).get("message")).startsWith("<b>LAUNCH FINISHED:</b>"));
  }

  @Test
  void namesWhatTelegramRefuses() {
    assertEquals(List.of("unsupported tag <h1>", "unsupported tag </h1>", "<b> is not closed", "a bare < (write &lt;)",
        "unknown name ${TYPO}"), preview(5, "<h1>x</h1> <b>${TYPO} a < b", 1L).get("problems"));
    assertEquals(List.of("unexpected </b>", "unexpected </i>"), preview(5, "<b><i>x</b></i>", 1L).get("problems"));
    assertEquals(List.of("longer than 4096 characters"), preview(5, "x".repeat(4097), 1L).get("problems"));
  }

  @Test
  void explainsHiddenComparison() {
    String template = "Failed${#NEW_FAILED}, new ${NEW_FAILED}${/NEW_FAILED}";

    assertEquals(List.of("The comparison is hidden: the project has no earlier finished launch \"Desktop <1>\" with "
        + "platform windows and provider not set"), preview(5, template, 1L).get("notes"));
    assertEquals(List.of(), preview(5, "Failed", 1L).get("notes"));

    comparison = () -> Optional.of(new LaunchComparison(4, 4, List.of(), 0));
    assertEquals(List.of(), preview(5, template, 1L).get("notes"));

    comparison = () -> {
      throw new IllegalStateException("no database");
    };
    assertEquals(List.of("The comparison is hidden: it failed, the reason is in the log of service-api"),
        preview(5, template, 1L).get("notes"));
  }

  @Test
  void hidesLaunchOfAnotherProject() {
    assertThrows(ReportPortalException.class, () -> preview(5, "x", 2L));
    assertThrows(ReportPortalException.class, () -> preview(6, "x", 1L));
    assertThrows(ReportPortalException.class, () -> preview(null, "x", 1L));
  }

  private Map<String, Object> preview(Object launchId, String template, Long projectId) {
    Map<String, Object> params = new HashMap<>(Map.of("projectId", projectId, "projectName", "docsserver"));
    params.put("launchId", launchId);
    params.put("template", template);
    return command.executeCommand(params);
  }

  private static Launch launch() {
    Launch launch = new Launch(5L);
    launch.setProjectId(1L);
    launch.setName("Desktop <1>");
    launch.setAttributes(Set.of(new ItemAttribute("platform", "windows", false)));
    return launch;
  }
}
