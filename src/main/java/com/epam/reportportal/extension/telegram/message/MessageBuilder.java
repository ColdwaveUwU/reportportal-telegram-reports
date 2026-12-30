/*
 * Copyright 2024 EPAM Systems
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
/*
 * Modified: part of reportportal-telegram-reports, based on plugin-telegram 1.1.0 by EPAM Systems.
 */
package com.epam.reportportal.extension.telegram.message;

import com.epam.reportportal.extension.telegram.comparison.LaunchComparison;
import com.epam.reportportal.extension.telegram.launch.LaunchValues;
import com.epam.reportportal.extension.telegram.launch.ReportedLaunch;
import com.epam.reportportal.extension.telegram.launch.ValueWriter;
import com.epam.reportportal.extension.telegram.rule.RuleSettings.Content;
import com.epam.reportportal.extension.telegram.template.HtmlProblems;
import com.epam.reportportal.extension.telegram.template.Keys;
import com.epam.reportportal.extension.telegram.template.MessageRenderer;
import com.epam.reportportal.extension.telegram.template.MistakeException;
import com.epam.reportportal.extension.telegram.template.TelegramHtml;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Function;
import org.apache.commons.lang3.StringUtils;

/**
 * Builds messages about launches by the settings of a rule.
 *
 * @author <a href="mailto:andrei_piankouski@epam.com">Andrei Piankouski</a>
 */
public class MessageBuilder {

  /**
   * Several times more than a message may have. A much longer template would take minutes to parse.
   */
  private static final int TEMPLATE_LENGTH = 20_000;
  /**
   * So many mistakes in braces are explained. A search for a similar name takes time.
   */
  private static final int EXPLAINED = 10;
  private static final String TOO_LONG = "the message is too long: the template repeats long values too many times";

  private final DefaultTemplates templates;

  private final BiFunction<Long, List<String>, Optional<LaunchComparison>> comparator;

  private final Function<Long, Optional<String>> logins;

  /**
   * @param comparator compares the launch with this id with the previous launch that has the same attributes; called only
   *                   when a value of the comparison is needed
   * @param logins     finds the login by the user id; called only when the owner is needed
   */
  public MessageBuilder(DefaultTemplates templates, BiFunction<Long, List<String>, Optional<LaunchComparison>> comparator,
      Function<Long, Optional<String>> logins) {
    this.templates = templates;
    this.comparator = comparator;
    this.logins = logins;
  }

  /**
   * Builds the reply about the finished triage of a launch.
   *
   * @param text a template to use instead of the template of the rule; a blank one is ignored
   */
  public LaunchMessage buildReply(ReportedLaunch reported, Content content, String text) {
    String template = StringUtils.firstNonBlank(text, content.triage().reply(), templates.getReply());
    return build(reported, content.withWholeText(template));
  }

  /**
   * Builds a message about a launch by the template of the rule, or by the default one. A passed launch may have a template
   * of its own. The text always fits the limits of Telegram, and the notes say what was shortened.
   */
  public LaunchMessage build(ReportedLaunch reported, Content ofRule) {
    Content content = ofRule.chooseFor(reported.launch().getStatus());
    Notes notes = new Notes();
    LaunchValues values = new LaunchValues(reported,
        new NotedComparison(reported.launch(), content.chooseCompared(), comparator, notes), logins, content.style());
    ValueWriter writer = new ValueWriter(values);
    String template = StringUtils.isBlank(content.template()) ? templates.getMessage() : content.template();
    if (template.length() + content.triage().text().length() > TEMPLATE_LENGTH) {
      return new LaunchMessage("", List.of("the template is longer than " + TEMPLATE_LENGTH + " characters"), notes, writer);
    }
    try {
      return fill(template, content, writer, notes);
    } catch (MistakeException e) {
      return new LaunchMessage("", List.of(e.getMessage()), notes, writer);
    }
  }

  /**
   * @throws MistakeException when the template takes too much time
   */
  private static LaunchMessage fill(String template, Content content, ValueWriter writer, Notes notes) {
    String textToCopy = content.triage().text();
    String code = CopiedText.write(textToCopy, writer, notes);
    /* When the template gives no text, the text for copying is not sent alone. */
    String alone = MessageRenderer.render(template, writer);
    boolean isEmpty = !MessageRenderer.isOverfull(alone) && TelegramHtml.isEmpty(alone);
    String text = MessageFitter.fill(code.isEmpty() || isEmpty ? template : template.stripTrailing() + code, writer, notes);

    List<String> problems = findProblems(text, template + "\n" + textToCopy, writer);
    problems.addAll(content.findProblems());
    if (!TelegramHtml.isShortEnough(text)) {
      notes.add("The template is too long for Telegram: the end of the message is cut");
      text = cutEnd(text, code);
    }
    return new LaunchMessage(text, problems.stream().distinct().toList(), notes, writer);
  }

  /**
   * @param code the text for copying: it stays whole at the end of the message
   */
  private static String cutEnd(String text, String code) {
    if (MessageRenderer.isOverfull(text)) {
      return EndCutter.cut(MessageFitter.clean(text), code);
    }
    String after = text.endsWith(code) ? code : "";
    return EndCutter.cut(StringUtils.removeEnd(text, after), after);
  }

  /**
   * @param written the template together with the text for copying
   */
  private static List<String> findProblems(String text, String written, ValueWriter writer) {
    /* The tags of an overfull text say nothing: its end is left out. */
    List<String> problems = new ArrayList<>(MessageRenderer.isOverfull(text) ? List.of(TOO_LONG) : HtmlProblems.find(text));
    List<String> unresolved = List.copyOf(MessageRenderer.findUnresolved(written, writer));
    unresolved.stream().limit(EXPLAINED).forEach(braces -> problems.add(explain(braces, writer.getValues())));
    if (unresolved.size() > EXPLAINED) {
      problems.add("there are " + (unresolved.size() - EXPLAINED) + " more mistakes in braces");
    }
    problems.addAll(writer.getProblems());
    return problems;
  }

  /**
   * Explains why some braces stay in the message. The explanation names the key without the braces, because ReportPortal
   * removes braces from error messages.
   */
  private static String explain(String braces, LaunchValues values) {
    String key = Keys.readInTemplate(braces);
    try {
      values.getKnown(key);
      return braces.contains("{#") ? "#" + key + " is not closed" : "/" + key + " closes nothing";
    } catch (MistakeException e) {
      return e.getMessage();
    }
  }
}
