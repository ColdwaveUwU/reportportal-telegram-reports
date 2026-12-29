package com.epam.reportportal.extension.telegram.command;

import com.epam.reportportal.extension.telegram.message.LaunchMessage;
import com.epam.reportportal.extension.telegram.message.MessageBuilder;
import com.epam.reportportal.extension.telegram.rule.TelegramRule;
import com.epam.reportportal.extension.telegram.sender.Outcome;
import com.epam.reportportal.extension.telegram.sender.RuleAddresses;
import com.epam.reportportal.extension.telegram.sender.TelegramMessage;
import com.epam.reportportal.extension.telegram.sender.TelegramSender;
import java.util.List;

/**
 * Replies to the message about a launch that its triage is done. Only the rules with Triage on do this.
 *
 * <p>This is a command of its own, not an option of {@link SendReportCommand}. An older version of the plugin would ignore
 * the option and send the whole report.
 */
public class SendReplyCommand extends RuleMessageCommand {

  public static final String NAME = "sendReply";

  public SendReplyCommand(Rights rights, MessageRequests requests, RuleAddresses addresses, MessageBuilder messageBuilder,
      TelegramSender sender) {
    super(rights, requests, addresses, messageBuilder, sender);
  }

  @Override
  public String getName() {
    return NAME;
  }

  @Override
  RuleChoice getChoice() {
    return RuleChoice.WITH_TRIAGE;
  }

  @Override
  LaunchMessage build(MessageRequest request, TelegramRule rule) {
    return messageBuilder.buildReply(request.reported(), rule.getSettings().content(), request.text());
  }

  @Override
  List<Outcome> send(List<TelegramMessage> messages) {
    return sender.replyAll(messages);
  }
}
