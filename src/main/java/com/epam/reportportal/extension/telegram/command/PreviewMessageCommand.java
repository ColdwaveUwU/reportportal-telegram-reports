package com.epam.reportportal.extension.telegram.command;

import com.epam.reportportal.extension.CommonPluginCommand;
import com.epam.reportportal.extension.telegram.launch.EntityFinder;
import com.epam.reportportal.extension.telegram.launch.ReportedLaunch;
import com.epam.reportportal.extension.telegram.message.DefaultTemplates;
import com.epam.reportportal.extension.telegram.message.LaunchMessage;
import com.epam.reportportal.extension.telegram.message.LaunchMessage.Verdict;
import com.epam.reportportal.extension.telegram.message.MessageBuilder;
import com.epam.reportportal.extension.telegram.rule.RuleDetails;
import com.epam.reportportal.extension.telegram.rule.RuleSettings;
import com.epam.reportportal.extension.telegram.template.HtmlProblems;
import com.epam.reportportal.extension.telegram.template.TelegramHtml;
import com.epam.ta.reportportal.entity.enums.LaunchModeEnum;
import com.epam.ta.reportportal.entity.launch.Launch;
import java.util.List;
import java.util.Map;

/**
 * Builds a message by a template for a launch and does not send it.
 *
 * <p>ReportPortal gives the project and has checked that the user belongs to it. A launch of another project is reported as
 * not found. An operator cannot preview a launch in the debug mode, because ReportPortal never shows such launches to
 * operators.
 */
public class PreviewMessageCommand implements CommonPluginCommand<Map<String, Object>> {

  public static final String NAME = "previewMessage";

  private final EntityFinder entities;
  private final MessageBuilder messageBuilder;
  private final DefaultTemplates templates;
  private final Rights rights;

  public PreviewMessageCommand(EntityFinder entities, MessageBuilder messageBuilder, DefaultTemplates templates,
      Rights rights) {
    this.entities = entities;
    this.messageBuilder = messageBuilder;
    this.templates = templates;
    this.rights = rights;
  }

  @Override
  public String getName() {
    return NAME;
  }

  /**
   * @param given {@code launchId}, {@code launchLink} and the settings of a rule: {@code messageTemplate},
   *              {@code passedTemplate}, {@code condition}, {@code comparedBy}, {@code timeZone}, {@code language},
   *              {@code failureLine}, {@code triage}, {@code triageText}, {@code triageReply}. With {@code reply} the
   *              command builds the reply about the finished triage. ReportPortal adds the project. Without a launch only
   *              the names of the values, the problems and the settings are useful
   * @return {@code message}, its {@code length} and the {@code limit}; {@code problems} and {@code notes}; {@code isDue} -
   *     whether the launch meets the condition - and {@code conditionProblem}; {@code values} - all the values by their
   *     keys; {@code settings} - the settings with the defaults; {@code defaultTemplate} and {@code defaultReply} - the
   *     templates of a rule that has none
   */
  @Override
  public Map<String, Object> executeCommand(Map<String, Object> given) {
    CommandParams params = new CommandParams(given);
    ReportedLaunch reported = new ReportedLaunch(params.getProjectName(), findLaunch(params), params.getLaunchLink());
    RuleSettings settings = params.readSettings();
    LaunchMessage message = params.isReply() ? messageBuilder.buildReply(reported, settings.content(), "")
        : messageBuilder.build(reported, settings.content());
    Verdict verdict = message.check(settings.autoReport().condition());
    /*
     * Take the notes before the values are listed. The list runs the comparison too, and its note does not belong to the
     * message.
     */
    List<String> notes = message.notes().getAll();
    /* Without a launch there are no values, so the text may be empty though nothing is wrong with the template. */
    List<String> problems = message.problems().stream()
        .filter(problem -> params.hasLaunch() || !problem.equals(HtmlProblems.EMPTY)).toList();
    Map<String, String> values = message.writer().toPlainText();
    return Map.ofEntries(Map.entry("message", message.text()),
        Map.entry("length", TelegramHtml.toPlainText(message.text()).length()),
        Map.entry("limit", TelegramHtml.LENGTH_LIMIT), Map.entry("problems", problems),
        Map.entry("notes", notes), Map.entry("isDue", verdict.isMet()),
        Map.entry("conditionProblem", verdict.mistake().orElse("")),
        Map.entry("values", values), Map.entry("settings", RuleDetails.describe(settings)),
        Map.entry("defaultTemplate", templates.getMessage()), Map.entry("defaultReply", templates.getReply()));
  }

  private Launch findLaunch(CommandParams params) {
    if (!params.hasLaunch()) {
      return new Launch();
    }
    Launch launch = entities.getLaunch(params.getLaunchId(), params.getProjectId());
    if (launch.getMode() == LaunchModeEnum.DEBUG) {
      rights.checkMaySeeDebugLaunches(params.getProjectId());
    }
    return launch;
  }
}
