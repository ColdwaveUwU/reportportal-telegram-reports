package com.epam.reportportal.extension.telegram.command;

import static com.epam.reportportal.rules.exception.ErrorType.ACCESS_DENIED;
import static com.epam.reportportal.rules.exception.ErrorType.BAD_REQUEST_ERROR;

import com.epam.reportportal.extension.CommonPluginCommand;
import com.epam.reportportal.extension.telegram.event.launch.resolver.AttachmentResolver;
import com.epam.reportportal.extension.telegram.event.launch.resolver.SenderCaseMatcher;
import com.epam.reportportal.extension.telegram.rule.RuleSettings;
import com.epam.reportportal.extension.telegram.sender.TelegramSender;
import com.epam.reportportal.extension.telegram.template.LaunchMessage;
import com.epam.reportportal.rules.exception.ErrorType;
import com.epam.reportportal.rules.exception.ReportPortalException;
import com.epam.ta.reportportal.commons.ReportPortalUser;
import com.epam.ta.reportportal.dao.LaunchRepository;
import com.epam.ta.reportportal.dao.ProjectRepository;
import com.epam.ta.reportportal.entity.launch.Launch;
import com.epam.ta.reportportal.entity.project.Project;
import com.epam.ta.reportportal.entity.project.ProjectRole;
import com.epam.ta.reportportal.entity.project.email.SenderCase;
import com.epam.ta.reportportal.entity.user.UserRole;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import org.apache.commons.lang3.math.NumberUtils;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Sends the report of a launch at once: by the button of ReportPortal, or by a tool after the launch is reviewed. It goes
 * to the chosen rule, or to every enabled rule the launch fits by its name and attributes; when to send, by the choice of
 * ReportPortal or by a condition of the rule, is for the automatic message and is not checked.
 */
public class SendReportCommand implements CommonPluginCommand<Map<String, Object>> {

  public static final String NAME = "sendReport";

  private final Supplier<ProjectRepository> projects;
  private final Supplier<LaunchRepository> launches;
  private final Supplier<SenderCaseMatcher> matcher;
  private final Supplier<AttachmentResolver> attachmentResolver;
  private final Supplier<TelegramSender> sender;
  private final Supplier<ReportPortalUser> currentUser;
  private final TransactionOperations transaction;

  /**
   * @param transaction one of its own and only for reading: ReportPortal runs a command in a transaction that at its end
   *                    writes the rules back as they were read, over what has been changed in them while Telegram answers
   */
  public SendReportCommand(Supplier<ProjectRepository> projects, Supplier<LaunchRepository> launches,
      Supplier<SenderCaseMatcher> matcher, Supplier<AttachmentResolver> attachmentResolver,
      Supplier<TelegramSender> sender, Supplier<ReportPortalUser> currentUser, TransactionOperations transaction) {
    this.projects = projects;
    this.launches = launches;
    this.matcher = matcher;
    this.attachmentResolver = attachmentResolver;
    this.sender = sender;
    this.currentUser = currentUser;
    this.transaction = transaction;
  }

  @Override
  public String getName() {
    return NAME;
  }

  /**
   * @param params {@code launchId}; optional {@code ruleId}, {@code text} - a template in place of the rule's own -,
   *               {@code launchLink} and {@code preview} - send nothing; the project is put by ReportPortal
   * @return {@code sent} - the names of the rules, {@code failed} - the reasons by the names of the rules; for a preview
   *     {@code messages} - what each rule would send and to which chat
   */
  @Override
  public Map<String, Object> executeCommand(Map<String, Object> params) {
    checkUserMaySend((Long) params.get("projectId"));
    return transaction.execute(status -> send(params));
  }

  private Map<String, Object> send(Map<String, Object> params) {
    Long projectId = (Long) params.get("projectId");
    long launchId = NumberUtils.toLong(String.valueOf(params.get("launchId")));
    Launch launch = launches.get().findById(launchId).filter(found -> Objects.equals(found.getProjectId(), projectId))
        .orElseThrow(() -> new ReportPortalException(ErrorType.LAUNCH_NOT_FOUND, launchId));
    Project project = projects.get().findById(projectId)
        .orElseThrow(() -> new ReportPortalException(ErrorType.PROJECT_NOT_FOUND, projectId));
    String launchLink = Objects.toString(params.get("launchLink"), "");
    String text = Objects.toString(params.get("text"), "");
    List<SenderCase> rules = findRules(project, launch, params.get("ruleId"));
    if (Boolean.TRUE.equals(params.get("preview"))) {
      return Map.of("messages", rules.stream().map(rule -> {
        RuleSettings settings = RuleSettings.of(rule).withTemplate(text);
        LaunchMessage message = attachmentResolver.get().resolve(project.getName(), launch, launchLink, settings);
        return Map.of("rule", rule.getRuleName(), "chat", settings.chatId(), "message", message.text(), "problems",
            message.problems());
      }).toList());
    }

    List<String> sent = new ArrayList<>();
    Map<String, String> failed = new LinkedHashMap<>();
    for (SenderCase rule : rules) {
      sender.get().send(project, rule, launch, launchLink, text).ifPresentOrElse(
          reason -> failed.put(rule.getRuleName(), reason), () -> sent.add(rule.getRuleName()));
    }
    return Map.of("sent", sent, "failed", failed);
  }

  private List<SenderCase> findRules(Project project, Launch launch, Object ruleId) {
    List<SenderCase> rules = project.getSenderCases().stream()
        .filter(rule -> TelegramSender.RULE_TYPE.equals(rule.getType()))
        .filter(rule -> ruleId == null ? rule.isEnabled() && matcher.get().isLaunchMatched(rule, launch)
            : String.valueOf(rule.getId()).equals(String.valueOf(ruleId)))
        .toList();
    if (rules.isEmpty()) {
      throw new ReportPortalException(BAD_REQUEST_ERROR, ruleId == null
          ? "No enabled Telegram rule of the project fits the launch" : "The project has no Telegram rule " + ruleId);
    }
    return rules;
  }

  /**
   * ReportPortal lets every user of a project run a command; a customer and an operator only read.
   */
  private void checkUserMaySend(Long projectId) {
    ReportPortalUser user = currentUser.get();
    boolean allowed = user != null && (user.getUserRole() == UserRole.ADMINISTRATOR
        || user.getProjectDetails().values().stream().anyMatch(
            details -> Objects.equals(details.getProjectId(), projectId) && details.getProjectRole() != null
                && details.getProjectRole().sameOrHigherThan(ProjectRole.MEMBER)));
    if (!allowed) {
      throw new ReportPortalException(ACCESS_DENIED, "A report is sent by a member of the project");
    }
  }
}
