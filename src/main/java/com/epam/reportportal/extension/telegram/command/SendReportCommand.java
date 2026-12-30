package com.epam.reportportal.extension.telegram.command;

import com.epam.reportportal.extension.telegram.message.LaunchMessage;
import com.epam.reportportal.extension.telegram.message.MessageBuilder;
import com.epam.reportportal.extension.telegram.rule.RuleSettings.Content;
import com.epam.reportportal.extension.telegram.rule.TelegramRule;
import com.epam.reportportal.extension.telegram.sender.Outcome;
import com.epam.reportportal.extension.telegram.sender.RuleAddresses;
import com.epam.reportportal.extension.telegram.sender.TelegramMessage;
import com.epam.reportportal.extension.telegram.sender.TelegramSender;
import java.util.List;
import org.apache.commons.lang3.StringUtils;

/**
 * Sends the report about a launch at once. A user calls it by a button in ReportPortal, a tool calls it after a review.
 *
 * <p>It has one more parameter, {@code template}: it replaces the template of the rule and keeps the triage text,
 * except for a passed launch with a message of its own.
 */
public class SendReportCommand extends RuleMessageCommand {

  public static final String NAME = "sendReport";

  public SendReportCommand(Rights rights, MessageRequests requests, RuleAddresses addresses, MessageBuilder messageBuilder,
      TelegramSender sender) {
    super(rights, requests, addresses, messageBuilder, sender);
  }

  @Override
  public String getName() {
    return NAME;
  }

  @Override
  RuleChoice getChoice() {
    return RuleChoice.ALL;
  }

  @Override
  LaunchMessage build(MessageRequest request, TelegramRule rule) {
    Content content = rule.getSettings().content();
    return messageBuilder.build(request.reported(), StringUtils.isBlank(request.text())
        ? content.withTemplate(request.template()) : content.withWholeText(request.text()));
  }

  @Override
  List<Outcome> send(List<TelegramMessage> messages) {
    return sender.sendAll(messages);
  }
}
