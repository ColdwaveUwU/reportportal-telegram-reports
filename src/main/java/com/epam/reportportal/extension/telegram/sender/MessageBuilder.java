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
package com.epam.reportportal.extension.telegram.sender;

import com.epam.reportportal.extension.telegram.comparison.LaunchComparator;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison;
import com.epam.reportportal.extension.telegram.rule.RuleSettings;
import com.epam.reportportal.extension.telegram.template.LaunchMessage;
import com.epam.reportportal.extension.telegram.template.LaunchValues;
import com.epam.reportportal.extension.telegram.template.MessageFitter;
import com.epam.reportportal.extension.telegram.template.MessageRenderer;
import com.epam.reportportal.extension.telegram.utils.TelegramHtml;
import com.epam.ta.reportportal.entity.ItemAttribute;
import com.epam.ta.reportportal.entity.launch.Launch;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Builds the message of a launch by the settings of a rule.
 *
 * @author <a href="mailto:andrei_piankouski@epam.com">Andrei Piankouski</a>
 */
public class MessageBuilder {

  private static final Logger LOGGER = LoggerFactory.getLogger(MessageBuilder.class);

  /**
   * Several times what a message may have; a much longer template would be read for minutes.
   */
  private static final int TEMPLATE_LENGTH = 20_000;

  private final Path defaultTemplate;

  private final BiFunction<Long, List<String>, Optional<LaunchComparison>> comparator;

  private final Function<Long, Optional<String>> logins;

  /**
   * @param defaultTemplate the file with the template of a rule that has none of its own
   * @param comparator      compares the launch of an id with the previous one of the same attributes; asked only when a
   *                        value of the comparison is
   * @param logins          finds the login of a user by the id; asked only when the owner of a launch is
   */
  public MessageBuilder(Path defaultTemplate, BiFunction<Long, List<String>, Optional<LaunchComparison>> comparator,
      Function<Long, Optional<String>> logins) {
    this.defaultTemplate = defaultTemplate;
    this.comparator = comparator;
    this.logins = logins;
  }

  /**
   * @return the template of a rule that has none of its own, as it is written
   */
  public String getDefaultTemplate() {
    try {
      return Files.readString(defaultTemplate);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /**
   * Builds the message of a launch by the template of the rule, or by the default one when the rule has none. The text is
   * within the limits of Telegram, whatever the launch has; the notes say what is shortened for that.
   */
  public LaunchMessage build(String projectName, Launch launch, String launchLink, RuleSettings settings) {
    List<String> notes = new ArrayList<>();
    LaunchValues values = new LaunchValues(projectName, launch, launchLink,
        () -> compare(launch, settings.comparedBy(), notes::add), logins, settings.style());
    String template = StringUtils.isBlank(settings.template()) ? getDefaultTemplate() : settings.template();
    if (template.length() > TEMPLATE_LENGTH) {
      return new LaunchMessage("", List.of("the template is longer than " + TEMPLATE_LENGTH + " characters"), notes,
          values);
    }
    String text = MessageFitter.fill(template, values, notes::add);

    List<String> problems = new ArrayList<>(TelegramHtml.findProblems(text));
    MessageRenderer.findUnresolved(template, values::write).forEach(braces -> problems.add(explain(braces, values)));
    problems.addAll(values.getProblems());
    problems.addAll(settings.style().problems());
    if (!TelegramHtml.isShortEnough(text)) {
      notes.add("The template is too long for Telegram: the end of the message is cut");
      text = TelegramHtml.cutEnd(text);
    }
    return new LaunchMessage(text, problems.stream().distinct().toList(), notes, values);
  }

  /**
   * Compares the launch with the previous one. Without a comparison its lines are hidden and the message looks cut, so the
   * reason is noted. A condition with it is not met when there is nothing to compare with, and is met when the comparison
   * fails.
   *
   * @throws RuntimeException when it fails
   */
  private Optional<LaunchComparison> compare(Launch launch, List<String> attributes, Consumer<String> notes) {
    if (launch.getId() == null) {
      return Optional.empty();
    }
    try {
      Optional<LaunchComparison> comparison = comparator.apply(launch.getId(), attributes);
      if (comparison.isEmpty()) {
        String required = attributes.stream().filter(LaunchComparator::isRequired)
            .map(key -> key + " " + getAttribute(launch, key)).collect(Collectors.joining(" and "));
        notes.accept(String.format("There is nothing to compare with: the project has no earlier finished launch \"%s\"%s",
            launch.getName(), required.isEmpty() ? "" : " with " + required));
      }
      return comparison;
    } catch (RuntimeException e) {
      LOGGER.warn("Launch {} is not compared with the previous one", launch.getId(), e);
      notes.accept("There is no comparison: it failed, the reason is in the log of service-api");
      throw e;
    }
  }

  private static String getAttribute(Launch launch, String key) {
    String values = Stream.ofNullable(launch.getAttributes()).flatMap(Set::stream)
        .filter(attribute -> key.equals(attribute.getKey())).map(ItemAttribute::getValue).sorted()
        .collect(Collectors.joining(", "));
    return values.isEmpty() ? "not set" : values;
  }

  /**
   * Says what is wrong with braces that stay in the message. They are named without the braces themselves, since
   * ReportPortal cuts those out of an error.
   */
  private static String explain(String braces, LaunchValues values) {
    String key = StringUtils.strip(StringUtils.substringBefore(braces, "|"), "${}#/? ");
    try {
      values.getKnown(key);
      return braces.contains("{#") ? "#" + key + " is not closed" : "/" + key + " closes nothing";
    } catch (IllegalArgumentException e) {
      return e.getMessage();
    }
  }
}
