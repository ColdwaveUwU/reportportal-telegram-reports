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
package com.epam.reportportal.extension.telegram.event.launch.resolver;

import com.epam.reportportal.extension.telegram.binary.MessageTemplateStore;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparator;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison.FailedTest;
import com.epam.reportportal.extension.telegram.factory.PropertyCollectorFactory;
import com.epam.reportportal.extension.telegram.model.enums.SlackEventType;
import com.epam.reportportal.extension.telegram.utils.MessageRenderer;
import com.epam.ta.reportportal.entity.ItemAttribute;
import com.epam.ta.reportportal.entity.launch.Launch;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * @author <a href="mailto:andrei_piankouski@epam.com">Andrei Piankouski</a>
 */
public class AttachmentResolver {

  private static final Logger LOGGER = LoggerFactory.getLogger(AttachmentResolver.class);

  private static final String LAUNCH_LINK = "LAUNCH_LINK";
  private static final String PROJECT_NAME = "PROJECT_NAME";
  private static final String NEW_FAILED = "NEW_FAILED";
  private static final String NEW_FAILED_LIST = "NEW_FAILED_LIST";
  private static final String FIXED = "FIXED";
  private static final String PREVIOUS_LAUNCH_NUMBER = "PREVIOUS_LAUNCH_NUMBER";
  private static final String PREVIOUS_LAUNCH_LINK = "PREVIOUS_LAUNCH_LINK";
  private static final List<String> COMPARISON_NAMES = List.of(NEW_FAILED, FIXED, PREVIOUS_LAUNCH_NUMBER,
      PREVIOUS_LAUNCH_LINK);

  private static final int LISTED_TESTS = 10;

  private final MessageTemplateStore messageTemplateStore;

  private final PropertyCollectorFactory propertyCollectorFactory;

  private final Function<Long, Optional<LaunchComparison>> comparator;

  /**
   * @param comparator compares the launch of an id with the previous one; asked only by a template that shows it
   */
  public AttachmentResolver(MessageTemplateStore messageTemplateStore,
      PropertyCollectorFactory propertyCollectorFactory,
      Function<Long, Optional<LaunchComparison>> comparator) {
    this.messageTemplateStore = messageTemplateStore;
    this.propertyCollectorFactory = propertyCollectorFactory;
    this.comparator = comparator;
  }

  /**
   * Builds the message of a launch by the template of the rule, or by the default one when the rule has none.
   */
  public String resolve(String projectName, Launch launch, String launchLink, String ruleTemplate) {
    String template = StringUtils.isBlank(ruleTemplate) ? readDefaultTemplate() : ruleTemplate;
    if (StringUtils.isEmpty(launchLink)) {
      template = template.replace("href=\"${LAUNCH_LINK}\"", "");
    }
    Map<String, String> values = collectValues(projectName, launch, launchLink);
    Map<String, String> markup = new HashMap<>();
    if (isCompared(template)) {
      collectComparison(launch, launchLink, values, markup);
    }
    return MessageRenderer.render(template, values, markup);
  }

  /**
   * Adds what changed since the previous launch. Without one the values are empty, so their sections are hidden.
   */
  private void collectComparison(Launch launch, String launchLink, Map<String, String> values,
      Map<String, String> markup) {
    COMPARISON_NAMES.forEach(name -> values.put(name, ""));
    markup.put(NEW_FAILED_LIST, "");
    compare(launch).ifPresent(comparison -> {
      values.put(NEW_FAILED, String.valueOf(comparison.newFailed().size()));
      values.put(FIXED, String.valueOf(comparison.fixed()));
      values.put(PREVIOUS_LAUNCH_NUMBER, String.valueOf(comparison.previousNumber()));
      if (StringUtils.isNotEmpty(launchLink)) {
        values.put(PREVIOUS_LAUNCH_LINK,
            StringUtils.substringBeforeLast(launchLink, "/") + "/" + comparison.previousId());
      }
      markup.put(NEW_FAILED_LIST, listTests(comparison.newFailed(), launchLink));
    });
  }

  private Optional<LaunchComparison> compare(Launch launch) {
    try {
      return comparator.apply(launch.getId());
    } catch (RuntimeException e) {
      LOGGER.warn("Launch {} is not compared with the previous one", launch.getId(), e);
      return Optional.empty();
    }
  }

  private String listTests(List<FailedTest> tests, String launchLink) {
    String list = tests.stream().limit(LISTED_TESTS).map(test -> {
      String name = MessageRenderer.escape(StringUtils.defaultString(test.name()));
      return StringUtils.isEmpty(launchLink) ? "• " + name : String.format("• <a href=\"%s/%s/log\">%s</a>",
          MessageRenderer.escape(launchLink), test.path().replace('.', '/'), name);
    }).collect(Collectors.joining("\n"));
    int hidden = tests.size() - LISTED_TESTS;
    return hidden > 0 ? list + "\n… +" + hidden : list;
  }

  /**
   * Tells why a message has no comparison with the previous launch though its template shows one: the blocks of the
   * comparison are hidden then, and the message looks cut.
   */
  public Optional<String> explainMissingComparison(Launch launch, String ruleTemplate) {
    if (!isCompared(StringUtils.defaultString(ruleTemplate))) {
      return Optional.empty();
    }
    try {
      return comparator.apply(launch.getId()).isPresent() ? Optional.empty() : Optional.of(String.format(
          "The comparison is hidden: the project has no earlier finished launch \"%s\" with %s", launch.getName(),
          LaunchComparator.MATCHED_ATTRIBUTES.stream().map(key -> key + " " + getAttribute(launch, key))
              .collect(Collectors.joining(" and "))));
    } catch (RuntimeException e) {
      LOGGER.warn("Launch {} is not compared with the previous one", launch.getId(), e);
      return Optional.of("The comparison is hidden: it failed, the reason is in the log of service-api");
    }
  }

  private static String getAttribute(Launch launch, String key) {
    String values = Stream.ofNullable(launch.getAttributes()).flatMap(Set::stream)
        .filter(attribute -> key.equals(attribute.getKey())).map(ItemAttribute::getValue).sorted()
        .collect(Collectors.joining(", "));
    return values.isEmpty() ? "not set" : values;
  }

  private static boolean isCompared(String template) {
    return COMPARISON_NAMES.stream().anyMatch(template::contains);
  }

  private String readDefaultTemplate() {
    File file = messageTemplateStore.get(SlackEventType.LAUNCH_FINISHED).get();
    try {
      return Files.readString(file.toPath());
    } catch (IOException e) {
      throw new RuntimeException(e);
    }
  }

  private Map<String, String> collectValues(String projectName, Launch launch, String launchLink) {
    Map<String, String> values = new HashMap<>();
    propertyCollectorFactory.getDefaultCollectors().forEach(collector -> collector.collect(launch)
        .forEach((property, value) -> values.put(property.getName(), value)));
    values.put(PROJECT_NAME, projectName);
    values.put(LAUNCH_LINK, StringUtils.defaultString(launchLink));
    return values;
  }
}
