package com.epam.reportportal.extension.telegram.command;

import static com.epam.reportportal.rules.exception.ErrorType.BAD_REQUEST_ERROR;

import com.epam.reportportal.extension.telegram.launch.EntityFinder;
import com.epam.reportportal.extension.telegram.launch.ReportedLaunch;
import com.epam.reportportal.extension.telegram.rule.ProjectRules;
import com.epam.reportportal.extension.telegram.rule.TelegramRule;
import com.epam.reportportal.rules.exception.ReportPortalException;
import com.epam.ta.reportportal.entity.launch.Launch;
import com.epam.ta.reportportal.entity.project.Project;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Finds the launch and the rules a sending command is asked about.
 */
public class MessageRequests {

  private final EntityFinder entities;
  private final TransactionOperations reading;

  /**
   * @param reading a read-only transaction. It throws when an earlier error has spoiled the transaction of ReportPortal,
   *                before any message is sent
   */
  public MessageRequests(EntityFinder entities, TransactionOperations reading) {
    this.entities = entities;
    this.reading = reading;
  }

  /**
   * @param use builds the messages while the transaction is open: a template may read more data of the launch
   * @throws ReportPortalException when the project has no such launch or no rule for it
   */
  <T> List<T> read(CommandParams params, RuleChoice choice, Function<MessageRequest, List<T>> use) {
    return reading.execute(status -> use.apply(find(params, choice)));
  }

  private MessageRequest find(CommandParams params, RuleChoice choice) {
    Launch launch = entities.getLaunch(params.getLaunchId(), params.getProjectId());
    Project project = entities.getProject(params.getProjectId());
    return new MessageRequest(new ReportedLaunch(project.getName(), launch, params.getLaunchLink()),
        findRules(project, launch, params, choice), params.getMessageText(), params.getTemplate());
  }

  /**
   * A rule chosen by its id is used for any launch. Without an id, the command takes every enabled rule that fits the name
   * and the attributes of the launch. The Auto-report settings of the rules are not checked. A draft is used alone, in
   * place of the saved rules.
   */
  private static List<TelegramRule> findRules(Project project, Launch launch, CommandParams params, RuleChoice choice) {
    Optional<String> ruleId = params.getRuleId();
    Stream<TelegramRule> candidates = params.hasDraft() ? params.getDraft().stream()
        : new ProjectRules(project).getAll().stream().filter(rule -> ruleId.map(String.valueOf(rule.getId())::equals)
            .orElseGet(() -> rule.isEnabled() && rule.fits(launch)));
    List<TelegramRule> rules = candidates.filter(choice.isWanted()).toList();
    if (rules.isEmpty()) {
      throw new ReportPortalException(BAD_REQUEST_ERROR,
          ruleId.map(id -> "The project has no Telegram rule " + id + choice.description())
              .orElse("No enabled Telegram rule of the project" + choice.description() + " fits the launch"));
    }
    return rules;
  }
}
