package com.epam.reportportal.extension.telegram.command;

import com.epam.reportportal.extension.CommonPluginCommand;
import com.epam.reportportal.extension.telegram.event.launch.resolver.AttachmentResolver;
import com.epam.reportportal.extension.telegram.rule.Condition;
import com.epam.reportportal.extension.telegram.rule.RuleSettings;
import com.epam.reportportal.extension.telegram.template.LaunchMessage;
import com.epam.reportportal.extension.telegram.utils.TelegramHtml;
import com.epam.reportportal.rules.exception.ErrorType;
import com.epam.reportportal.rules.exception.ReportPortalException;
import com.epam.ta.reportportal.entity.launch.Launch;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import org.apache.commons.lang3.math.NumberUtils;

/**
 * Builds the message of a template for a launch without sending it. The project comes from ReportPortal, which has checked
 * that the user is in it; a launch of another project is reported as not found.
 */
public class PreviewMessageCommand implements CommonPluginCommand<Map<String, Object>> {

  public static final String NAME = "previewMessage";

  private final Function<Long, Optional<Launch>> launches;
  private final Supplier<AttachmentResolver> attachmentResolver;

  public PreviewMessageCommand(Function<Long, Optional<Launch>> launches,
      Supplier<AttachmentResolver> attachmentResolver) {
    this.launches = launches;
    this.attachmentResolver = attachmentResolver;
  }

  @Override
  public String getName() {
    return NAME;
  }

  /**
   * @param params {@code launchId}, {@code launchLink} and the details of a rule: {@code messageTemplate},
   *               {@code condition}, {@code comparedBy}; the project is put by ReportPortal. Without a launch only what
   *               does not depend on one is of use: the keys of the values and the problems
   * @return the {@code message} and its {@code length}, {@code problems} and {@code notes}; {@code isDue} - whether the
   *     launch meets the condition - or {@code conditionProblem}; {@code values} - what a template can show, by the keys
   */
  @Override
  public Map<String, Object> executeCommand(Map<String, Object> params) {
    Launch launch = findLaunch(Objects.toString(params.get("launchId"), ""), params.get("projectId"));
    RuleSettings settings = RuleSettings.of(params);
    LaunchMessage message = attachmentResolver.get().resolve(String.valueOf(params.get("projectName")), launch,
        Objects.toString(params.get("launchLink"), ""), settings);
    boolean isDue = false;
    String conditionProblem = "";
    try {
      isDue = Condition.isMet(settings.condition(), message.values());
    } catch (IllegalArgumentException e) {
      conditionProblem = e.getMessage();
    }
    List<String> notes = List.copyOf(message.notes());
    return Map.of("message", message.text(), "length", TelegramHtml.toPlainText(message.text()).length(),
        "problems", message.problems(), "notes", notes, "isDue", isDue, "conditionProblem", conditionProblem,
        "values", message.values().toPlainText());
  }

  private Launch findLaunch(String id, Object projectId) {
    if (id.isEmpty()) {
      return new Launch();
    }
    long launchId = NumberUtils.toLong(id);
    return launches.apply(launchId).filter(found -> Objects.equals(found.getProjectId(), projectId))
        .orElseThrow(() -> new ReportPortalException(ErrorType.LAUNCH_NOT_FOUND, launchId));
  }
}
