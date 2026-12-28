package com.epam.reportportal.extension.telegram.command;

import com.epam.reportportal.extension.CommonPluginCommand;
import com.epam.reportportal.extension.telegram.rule.Condition;
import com.epam.reportportal.extension.telegram.rule.RuleSettings;
import com.epam.reportportal.extension.telegram.sender.MessageBuilder;
import com.epam.reportportal.extension.telegram.template.LaunchMessage;
import com.epam.reportportal.extension.telegram.utils.TelegramHtml;
import com.epam.reportportal.rules.exception.ErrorType;
import com.epam.reportportal.rules.exception.ReportPortalException;
import com.epam.ta.reportportal.commons.ReportPortalUser;
import com.epam.ta.reportportal.entity.enums.LaunchModeEnum;
import com.epam.ta.reportportal.entity.launch.Launch;
import com.epam.ta.reportportal.entity.project.ProjectRole;
import com.epam.ta.reportportal.entity.user.UserRole;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import org.apache.commons.lang3.math.NumberUtils;

/**
 * Builds the message of a template for a launch without sending it. The project comes from ReportPortal, which has checked
 * that the user is in it; a launch of another project is reported as not found. An operator is shown no launch in the
 * debug mode, as nowhere in ReportPortal.
 */
public class PreviewMessageCommand implements CommonPluginCommand<Map<String, Object>> {

  public static final String NAME = "previewMessage";

  private final Function<Long, Optional<Launch>> launches;
  private final Supplier<MessageBuilder> messageBuilder;
  private final Supplier<ReportPortalUser> currentUser;

  public PreviewMessageCommand(Function<Long, Optional<Launch>> launches,
      Supplier<MessageBuilder> messageBuilder, Supplier<ReportPortalUser> currentUser) {
    this.launches = launches;
    this.messageBuilder = messageBuilder;
    this.currentUser = currentUser;
  }

  @Override
  public String getName() {
    return NAME;
  }

  /**
   * @param params {@code launchId}, {@code launchLink} and the details of a rule: {@code messageTemplate},
   *               {@code condition}, {@code comparedBy}, {@code timeZone}, {@code language}, {@code failureLine}; the
   *               project is put by ReportPortal. Without a launch only what does not depend on one is of use: the keys
   *               of the values, the problems and the settings
   * @return the {@code message}, its {@code length} and the {@code limit} of it, {@code problems} and {@code notes};
   *     {@code isDue} - whether the launch meets the condition - or {@code conditionProblem}; {@code values} - what a
   *     template can show, by the keys; {@code settings} - what the rule has after the defaults are taken;
   *     {@code defaultTemplate} - the template of a rule without one
   */
  @Override
  public Map<String, Object> executeCommand(Map<String, Object> params) {
    Launch launch = findLaunch(Objects.toString(params.get("launchId"), ""), params.get("projectId"));
    RuleSettings settings = RuleSettings.of(params);
    LaunchMessage message = messageBuilder.get().build(String.valueOf(params.get("projectName")), launch,
        Objects.toString(params.get("launchLink"), ""), settings);
    boolean isDue = false;
    String conditionProblem = "";
    try {
      isDue = Condition.isMet(settings.condition(), message.values());
    } catch (IllegalArgumentException e) {
      conditionProblem = e.getMessage();
    }
    /* Before the values: all of them are asked for there, those of the comparison too, and it may leave a note. */
    List<String> notes = List.copyOf(message.notes());
    Map<String, String> values = message.values().toPlainText();
    return Map.of("message", message.text(), "length", TelegramHtml.toPlainText(message.text()).length(),
        "limit", TelegramHtml.LENGTH_LIMIT, "problems", message.problems(), "notes", notes,
        "isDue", isDue, "conditionProblem", conditionProblem, "values", values, "settings", describe(settings),
        "defaultTemplate", messageBuilder.get().getDefaultTemplate());
  }

  private static Map<String, Object> describe(RuleSettings settings) {
    return Map.of("comparedBy", settings.comparedBy(),
        "analysisQuietMinutes", toMinutes(settings.waiting().quiet()),
        "analysisLimitMinutes", toMinutes(settings.waiting().limit()),
        "timeZone", settings.style().zone().getId(), "language", settings.style().language().toLanguageTag(),
        "failureLine", settings.style().failureLine());
  }

  private static double toMinutes(Duration duration) {
    return duration.toSeconds() / 60.0;
  }

  private Launch findLaunch(String id, Object projectId) {
    if (id.isEmpty()) {
      return new Launch();
    }
    long launchId = NumberUtils.toLong(id);
    Launch launch = launches.apply(launchId).filter(found -> Objects.equals(found.getProjectId(), projectId))
        .orElseThrow(() -> new ReportPortalException(ErrorType.LAUNCH_NOT_FOUND, launchId));
    if (launch.getMode() == LaunchModeEnum.DEBUG && !maySeeDebug(currentUser.get(), projectId)) {
      throw new ReportPortalException(ErrorType.ACCESS_DENIED, "An operator does not see launches in the debug mode");
    }
    return launch;
  }

  private static boolean maySeeDebug(ReportPortalUser user, Object projectId) {
    return user != null && (user.getUserRole() == UserRole.ADMINISTRATOR
        || user.getProjectDetails().values().stream().anyMatch(
            details -> Objects.equals(details.getProjectId(), projectId) && details.getProjectRole() != null
                && details.getProjectRole() != ProjectRole.OPERATOR));
  }
}
