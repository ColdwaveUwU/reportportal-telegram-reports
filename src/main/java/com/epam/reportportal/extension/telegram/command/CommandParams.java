package com.epam.reportportal.extension.telegram.command;

import com.epam.reportportal.extension.telegram.launch.ReportedLaunch;
import com.epam.reportportal.extension.telegram.rule.RuleDetails;
import com.epam.reportportal.extension.telegram.rule.RuleSettings;
import com.epam.reportportal.extension.telegram.rule.TelegramRule;
import com.epam.reportportal.rules.exception.ErrorType;
import com.epam.reportportal.rules.exception.ReportPortalException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.apache.commons.lang3.math.NumberUtils;

/**
 * Reads the parameters of a command by their names. The parameters come as JSON, so a value may have any type.
 */
final class CommandParams {

  private static final String PROJECT_ID = "projectId";
  private static final String PROJECT_NAME = "projectName";
  private static final String LAUNCH_ID = "launchId";
  private static final String LAUNCH_LINK = "launchLink";
  private static final String RULE_ID = "ruleId";
  private static final String DRAFT = "draft";
  private static final String DRAFT_NAME = "ruleName";
  private static final String DRAFT_DETAILS = "ruleDetails";
  private static final String TEXT = "text";
  private static final String TEMPLATE = "template";
  private static final String PREVIEW = "preview";
  private static final String REPLY = "reply";
  private static final String CHATS = "chatIds";

  private final Map<String, Object> params;

  CommandParams(Map<String, Object> params) {
    this.params = params;
  }

  /**
   * ReportPortal sets the project itself, after it has checked that the user belongs to it.
   */
  Long getProjectId() {
    return (Long) params.get(PROJECT_ID);
  }

  String getProjectName() {
    return String.valueOf(params.get(PROJECT_NAME));
  }

  boolean hasLaunch() {
    return !read(LAUNCH_ID).isEmpty();
  }

  /**
   * @return 0 when the parameter is not a number; no launch has this id
   */
  long getLaunchId() {
    return NumberUtils.toLong(read(LAUNCH_ID));
  }

  /**
   * @throws ReportPortalException when the address is too long to be one
   */
  String getLaunchLink() {
    String link = read(LAUNCH_LINK);
    if (link.length() > ReportedLaunch.LONGEST_LINK) {
      throw new ReportPortalException(ErrorType.BAD_REQUEST_ERROR,
          LAUNCH_LINK + " is longer than " + ReportedLaunch.LONGEST_LINK + " characters");
    }
    return link;
  }

  Optional<String> getRuleId() {
    return find(RULE_ID);
  }

  boolean hasDraft() {
    return params.containsKey(DRAFT);
  }

  /**
   * @return a rule that is not saved: the user tries it before saving
   */
  Optional<TelegramRule> getDraft() {
    if (!(params.get(DRAFT) instanceof Map<?, ?> draft)) {
      return Optional.empty();
    }
    Map<String, Object> details = new HashMap<>();
    if (draft.get(DRAFT_DETAILS) instanceof Map<?, ?> given) {
      given.forEach((name, value) -> details.put(String.valueOf(name), value));
    }
    return Optional.of(TelegramRule.ofDraft(Objects.toString(draft.get(DRAFT_NAME), ""), details));
  }

  /**
   * @return the text to send instead of the message of a rule, may be empty
   */
  String getMessageText() {
    return read(TEXT);
  }

  String getTemplate() {
    return read(TEMPLATE);
  }

  boolean isPreview() {
    return isOn(PREVIEW);
  }

  boolean isReply() {
    return isOn(REPLY);
  }

  /**
   * @return the chats as they are saved in the rules
   */
  List<String> getChats() {
    return params.get(CHATS) instanceof List<?> chats ? chats.stream().map(String::valueOf).toList() : List.of();
  }

  /**
   * Reads the settings of a rule. They have the same names here as in the rule.
   */
  RuleSettings readSettings() {
    return RuleDetails.read(params);
  }

  /**
   * @param name of a rule setting or of any other parameter
   */
  Optional<String> find(String name) {
    return Optional.ofNullable(params.get(name)).map(String::valueOf);
  }

  private String read(String name) {
    return Objects.toString(params.get(name), "");
  }

  private boolean isOn(String name) {
    return "true".equals(read(name).strip());
  }
}
