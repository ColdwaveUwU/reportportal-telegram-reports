package com.epam.reportportal.extension.telegram.command;

import static com.epam.reportportal.extension.telegram.TestRepositories.repository;
import static com.epam.reportportal.extension.telegram.TestSecrets.SECRETS;
import static com.epam.reportportal.extension.telegram.TestUsers.user;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.epam.reportportal.extension.CommonPluginCommand;
import com.epam.reportportal.extension.telegram.TestLaunches;
import com.epam.reportportal.extension.telegram.TestMessages;
import com.epam.reportportal.extension.telegram.TestRules;
import com.epam.reportportal.extension.telegram.TestTelegram;
import com.epam.reportportal.extension.telegram.TestTelegram.Answer;
import com.epam.reportportal.extension.telegram.TestTransactions;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison;
import com.epam.reportportal.extension.telegram.launch.EntityFinder;
import com.epam.reportportal.extension.telegram.message.MessageBuilder;
import com.epam.reportportal.extension.telegram.rule.RuleDetails;
import com.epam.reportportal.extension.telegram.sender.RuleAddresses;
import com.epam.reportportal.extension.telegram.sender.TelegramApi;
import com.epam.reportportal.extension.telegram.sender.TelegramSender;
import com.epam.ta.reportportal.commons.ReportPortalUser;
import com.epam.ta.reportportal.dao.LaunchRepository;
import com.epam.ta.reportportal.dao.ProjectRepository;
import com.epam.ta.reportportal.entity.enums.SendCase;
import com.epam.ta.reportportal.entity.enums.StatusEnum;
import com.epam.ta.reportportal.entity.launch.Launch;
import com.epam.ta.reportportal.entity.project.Project;
import com.epam.ta.reportportal.entity.project.ProjectRole;
import com.epam.ta.reportportal.entity.project.email.SenderCase;
import com.epam.ta.reportportal.entity.user.UserRole;
import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.apache.commons.lang3.StringUtils;

/**
 * The sending commands with a project of five rules. Telegram can be told to refuse a message.
 */
abstract class SendingFixture {

  final List<String> sent = new ArrayList<>();
  final Map<List<String>, LaunchComparison> comparisons = new HashMap<>();
  /** Additional settings of the first rule. */
  final Map<String, Object> settings = new HashMap<>();
  /** The ids of the sent messages by the texts of the messages in the log. */
  final Map<String, Long> remembered = new HashMap<>();
  String refusal = "";
  /** The chat that Telegram refuses; empty for every chat. */
  String refusedChat = "";
  int refusalStatus = 400;
  boolean isUnreachable;
  int tries;
  final TestTransactions transactions = new TestTransactions();
  StatusEnum status = StatusEnum.FAILED;
  ReportPortalUser user = user(UserRole.USER, ProjectRole.MEMBER, 1L);

  /**
   * Creates a command. The parameters are the same as in the constructors of the commands.
   */
  private interface CommandMaker {

    CommonPluginCommand<Map<String, Object>> make(Rights rights, MessageRequests requests, RuleAddresses addresses,
        MessageBuilder messageBuilder, TelegramSender sender);
  }

  Map<String, Object> send(Map<String, Object> request) {
    return run(SendReportCommand::new, request);
  }

  Map<String, Object> reply(Map<String, Object> request) {
    return run(SendReplyCommand::new, request);
  }

  private Map<String, Object> run(CommandMaker maker, Map<String, Object> request) {
    Project project = new Project(1L, "demo");
    SenderCase email = rule(4, "email", "4", Set.of(), true);
    email.setType("email");
    SenderCase desktop = rule(1, "desktop", "1", Set.of("Desktop"), true);
    desktop.getRuleDetails().getOptions().putAll(settings);
    project.setSenderCases(new LinkedHashSet<>(List.of(desktop,
        rule(2, "mobile", "2", Set.of("Mobile"), true), rule(3, "off", "3", Set.of(), false), email,
        rule(5, "nothing to say", "@channel", Set.of(), true))));
    MessageBuilder builder = TestMessages.builder((id, attributes) -> Optional.ofNullable(comparisons.get(attributes)));
    TelegramSender sender = new TelegramSender(new TelegramApi(new TestTelegram(this::answer), "https://telegram.example"),
        TestMessages.sentMessages(remembered));
    Map<String, Object> params = new HashMap<>(request);
    params.put("projectId", 1L);
    params.put("projectName", "demo");
    Launch launch = launch(5L, 1L);
    launch.setStatus(status);
    MessageRequests requests = new MessageRequests(new EntityFinder(
        repository(ProjectRepository.class, Map.of(1L, project)::get),
        repository(LaunchRepository.class, Map.of(5L, launch, 6L, launch(6L, 2L))::get)), transactions);
    return maker.make(new Rights(() -> user), requests, new RuleAddresses(SECRETS), builder, sender).executeCommand(params);
  }

  Answer answer(URI address, Map<String, Object> message) throws IOException {
    assertEquals(0, transactions.countOpen(), "the database is held while Telegram answers");
    tries++;
    if (isUnreachable) {
      throw new ConnectException();
    }
    if (!refusal.isEmpty() && (refusedChat.isEmpty() || refusedChat.equals(message.get("chat_id")))) {
      return new Answer(refusalStatus, refusal);
    }
    String token = StringUtils.substringBetween(address.getPath(), "/bot", "/");
    String reply = message.get("reply_parameters") instanceof Map<?, ?> given
        ? " - in reply to " + given.get("message_id") : "";
    sent.add(StringUtils.removeStart(token, "1:") + " " + message.get("chat_id") + ": " + message.get("text") + reply);
    return new Answer(200, "{\"ok\":true,\"result\":{\"message_id\":" + (100 + sent.size()) + "}}");
  }

  static SenderCase rule(long id, String name, String chatId, Set<String> launchNames, boolean enabled) {
    SenderCase rule = TestRules.rule(id, name, Map.of("chatId", SECRETS.encrypt(1L, RuleDetails.CHAT, chatId), "apiKey",
        SECRETS.encrypt(1L, RuleDetails.TOKEN, "1:key"), "condition", "{passingRate} < 1", "messageTemplate",
        "nothing to say".equals(name) ? "{description}" : "rule of {name}"));
    rule.setEnabled(enabled);
    rule.setSendCase(SendCase.MORE_50);
    rule.setLaunchNames(launchNames);
    return rule;
  }

  static Launch launch(Long id, Long projectId) {
    Launch launch = TestLaunches.launch(id);
    launch.setProjectId(projectId);
    return launch;
  }
}
