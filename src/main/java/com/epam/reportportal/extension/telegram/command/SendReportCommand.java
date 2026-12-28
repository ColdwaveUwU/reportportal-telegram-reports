package com.epam.reportportal.extension.telegram.command;

import static com.epam.reportportal.rules.exception.ErrorType.ACCESS_DENIED;
import static com.epam.reportportal.rules.exception.ErrorType.BAD_REQUEST_ERROR;

import com.epam.reportportal.extension.CommonPluginCommand;
import com.epam.reportportal.extension.telegram.rule.RuleSecrets;
import com.epam.reportportal.extension.telegram.rule.RuleSecrets.UnreadableException;
import com.epam.reportportal.extension.telegram.rule.RuleSettings;
import com.epam.reportportal.extension.telegram.rule.SenderCaseMatcher;
import com.epam.reportportal.extension.telegram.sender.Failure;
import com.epam.reportportal.extension.telegram.sender.MessageBuilder;
import com.epam.reportportal.extension.telegram.sender.TelegramMessage;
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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Sends the report of a launch at once: by the button of ReportPortal, or by a tool after the launch is reviewed. It goes
 * to the chosen rule, or to every enabled rule the launch fits by its name and attributes; whether and when the rule sends
 * by itself is for the automatic message and is not checked.
 */
public class SendReportCommand implements CommonPluginCommand<Map<String, Object>> {

  public static final String NAME = "sendReport";
  /**
   * Not an option of the first command: an earlier version of the plugin would not notice it and would send a whole report.
   */
  public static final String REPLY_NAME = "sendReply";

  private static final Logger LOGGER = LoggerFactory.getLogger(SendReportCommand.class);

  /**
   * The id of a group in an answer of Telegram, which names the new one of a group that has been upgraded.
   */
  private static final Pattern CHAT = Pattern.compile("-\\d{5,}");

  private final Supplier<ProjectRepository> projects;
  private final Supplier<LaunchRepository> launches;
  private final Supplier<SenderCaseMatcher> matcher;
  private final Supplier<MessageBuilder> messageBuilder;
  private final Supplier<TelegramSender> sender;
  private final Supplier<RuleSecrets> secrets;
  private final Supplier<ReportPortalUser> currentUser;
  private final TransactionOperations transaction;
  private final boolean isReply;

  /**
   * @param transaction one of its own and only for reading: ReportPortal runs a command in a transaction that at its end
   *                    writes the rules back as they were read, over what has been changed in them meanwhile
   * @param isReply     whether the command tells that the triage of a launch is done, in reply to the message about it; only
   *                    the rules with the triage do that
   */
  public SendReportCommand(Supplier<ProjectRepository> projects, Supplier<LaunchRepository> launches,
      Supplier<SenderCaseMatcher> matcher, Supplier<MessageBuilder> messageBuilder,
      Supplier<TelegramSender> sender, Supplier<RuleSecrets> secrets, Supplier<ReportPortalUser> currentUser,
      TransactionOperations transaction, boolean isReply) {
    this.projects = projects;
    this.launches = launches;
    this.matcher = matcher;
    this.messageBuilder = messageBuilder;
    this.sender = sender;
    this.secrets = secrets;
    this.currentUser = currentUser;
    this.transaction = transaction;
    this.isReply = isReply;
  }

  @Override
  public String getName() {
    return isReply ? REPLY_NAME : NAME;
  }

  /**
   * @param params {@code launchId}; optional {@code ruleId}, {@code text} - what to send in place of the message or of the
   *               reply of the rule -, {@code template} - only the template of the message is another one -,
   *               {@code launchLink} and {@code preview} - send nothing; the project is put by ReportPortal
   * @return {@code sent} - the names of the rules, {@code failed} - the reasons by the names of the rules; for a preview
   *     {@code messages} - what each rule would send and to which chat; those who may not change the rules get a mark in
   *     its place, which is another one when the chat is changed
   */
  @Override
  public Map<String, Object> executeCommand(Map<String, Object> params) {
    if (!Rights.hasRole(currentUser.get(), params.get("projectId"), ProjectRole.MEMBER)) {
      throw new ReportPortalException(ACCESS_DENIED, "A report is sent by a member of the project");
    }
    return Boolean.TRUE.equals(params.get("preview")) ? transaction.execute(status -> preview(find(params)))
        : send(params);
  }

  private Map<String, Object> preview(Request request) {
    boolean isChatShown = Rights.mayChangeRules(currentUser.get(), request.project().getId());
    return Map.of("messages", request.rules().stream().map(rule -> {
      RuleSettings settings = RuleSettings.of(rule);
      LaunchMessage message = resolve(request, settings);
      List<String> problems = new ArrayList<>(message.problems());
      problems.addAll(TelegramSender.findGaps(settings));
      show(request, RuleSecrets.TOKEN, settings.apiKey(), problems);
      String chat = show(request, RuleSecrets.CHAT, settings.chatId(), problems);
      return Map.of("rule", rule.getRuleName(), "chat", isChatShown ? chat : getMark(settings.chatId()),
          "message", message.text(), "problems", problems);
    }).toList());
  }

  private String show(Request request, String field, String saved, List<String> problems) {
    try {
      return secrets.get().show(request.project().getId(), field, saved);
    } catch (UnreadableException e) {
      problems.add(e.getMessage());
      return "";
    }
  }

  /**
   * @param saved the chat as the rule has it, so the mark tells no more than the rule itself
   */
  private static String getMark(String saved) {
    return saved.isEmpty() ? "" : "hidden " + DigestUtils.sha256Hex(saved).substring(0, 8);
  }

  /**
   * The new id of a group is for those who may put it in the rule.
   */
  private static String hideChat(String reason) {
    String told = CHAT.matcher(reason).replaceAll("***");
    return told.equals(reason) ? reason : told + " (a manager of the project is told the id)";
  }

  /**
   * Builds the messages while the database is at hand and sends them when it is let go. The user waits for the answer, so
   * nothing is tried twice, and the rest is not tried when Telegram is not reached.
   */
  private Map<String, Object> send(Map<String, Object> params) {
    Map<String, String> failed = new LinkedHashMap<>();
    List<TelegramMessage> messages = transaction.execute(status -> build(find(params), failed));
    boolean isChatShown = Rights.mayChangeRules(currentUser.get(), params.get("projectId"));
    List<String> sent = new ArrayList<>();
    Optional<Failure> unreachable = Optional.empty();
    Function<TelegramMessage, Optional<Failure>> sending = isReply ? sender.get()::reply : sender.get()::send;
    for (TelegramMessage message : messages) {
      Optional<Failure> failure = unreachable.isPresent() ? unreachable : sending.apply(message);
      failure.ifPresentOrElse(reason -> {
        LOGGER.error("The message of {} is not sent: {}", message, reason.reason());
        failed.put(message.rule(), isChatShown ? reason.reason() : hideChat(reason.reason()));
      }, () -> sent.add(message.rule()));
      unreachable = failure.filter(reason -> reason.kind() == Failure.Kind.UNREACHABLE);
    }
    return Map.of("sent", sent, "failed", failed);
  }

  /**
   * @param failed gets the reasons of the messages that are not good to send
   */
  private List<TelegramMessage> build(Request request, Map<String, String> failed) {
    List<TelegramMessage> messages = new ArrayList<>();
    for (SenderCase rule : request.rules()) {
      try {
        RuleSettings settings = RuleSettings.of(rule);
        LaunchMessage message = resolve(request, settings);
        if (message.problems().isEmpty()) {
          messages.add(address(request, rule, settings, message));
        } else {
          failed.put(rule.getRuleName(), String.join("; ", message.problems()));
        }
      } catch (UnreadableException e) {
        failed.put(rule.getRuleName(), e.getMessage());
      } catch (RuntimeException e) {
        LOGGER.error("The message of rule '{}' for launch {} is not built", rule.getRuleName(), request.launch().getId(),
            e);
        failed.put(rule.getRuleName(), e.getClass().getSimpleName());
      }
    }
    return messages;
  }

  private LaunchMessage resolve(Request request, RuleSettings settings) {
    MessageBuilder builder = messageBuilder.get();
    String project = request.project().getName();
    if (isReply) {
      return builder.buildReply(project, request.launch(), request.launchLink(), settings, request.text());
    }
    return builder.build(project, request.launch(), request.launchLink(), StringUtils.isBlank(request.text())
        ? settings.withTemplate(request.template()) : settings.withText(request.text()));
  }

  private TelegramMessage address(Request request, SenderCase rule, RuleSettings settings, LaunchMessage message) {
    return sender.get().address(request.project(), rule, request.launch().getId(), settings, message.text());
  }

  private Request find(Map<String, Object> params) {
    Long projectId = (Long) params.get("projectId");
    long launchId = NumberUtils.toLong(String.valueOf(params.get("launchId")));
    Launch launch = launches.get().findById(launchId).filter(found -> Objects.equals(found.getProjectId(), projectId))
        .orElseThrow(() -> new ReportPortalException(ErrorType.LAUNCH_NOT_FOUND, launchId));
    Project project = projects.get().findById(projectId)
        .orElseThrow(() -> new ReportPortalException(ErrorType.PROJECT_NOT_FOUND, projectId));
    return new Request(project, launch, Objects.toString(params.get("launchLink"), ""),
        Objects.toString(params.get("text"), ""), Objects.toString(params.get("template"), ""),
        findRules(project, launch, params.get("ruleId")));
  }

  private List<SenderCase> findRules(Project project, Launch launch, Object ruleId) {
    List<SenderCase> rules = project.getSenderCases().stream()
        .filter(rule -> TelegramSender.RULE_TYPE.equals(rule.getType()))
        .filter(rule -> ruleId == null ? rule.isEnabled() && matcher.get().isLaunchMatched(rule, launch)
            : String.valueOf(rule.getId()).equals(String.valueOf(ruleId)))
        .filter(rule -> !isReply || RuleSettings.of(rule).triage().isOn())
        .sorted(Comparator.comparing(SenderCase::getId)).toList();
    if (rules.isEmpty()) {
      String triage = isReply ? " with Triage on" : "";
      throw new ReportPortalException(BAD_REQUEST_ERROR, ruleId == null
          ? "No enabled Telegram rule of the project" + triage + " fits the launch"
          : "The project has no Telegram rule " + ruleId + triage);
    }
    return rules;
  }

  /**
   * What is asked for, as it is in the database.
   */
  private record Request(Project project, Launch launch, String launchLink, String text, String template,
                         List<SenderCase> rules) {

  }
}
