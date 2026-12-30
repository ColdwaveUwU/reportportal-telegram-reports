package com.epam.reportportal.extension.telegram;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.epam.reportportal.extension.telegram.command.PreviewMessageCommand;
import com.epam.reportportal.extension.telegram.command.Rights;
import com.epam.reportportal.extension.telegram.launch.EntityFinder;
import com.epam.reportportal.extension.telegram.rule.ProjectSwitches;
import com.epam.reportportal.extension.telegram.rule.RuleDetails;
import com.epam.reportportal.extension.telegram.rule.TelegramRule;
import com.epam.ta.reportportal.entity.ItemAttribute;
import com.epam.ta.reportportal.entity.enums.LogicalOperator;
import com.epam.ta.reportportal.entity.launch.Launch;
import com.epam.ta.reportportal.entity.project.email.LaunchAttributeRule;
import com.epam.ta.reportportal.entity.project.email.SenderCase;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/**
 * Compares the names in the server with the contract that the page relies on.
 */
class ContractTest {

  private final Contract contract = Contract.read();

  ContractTest() throws IOException {
  }

  @Test
  void hasOneNameEverywhere() throws IOException {
    Properties build = new Properties();
    try (Reader file = Files.newBufferedReader(Path.of("gradle.properties"))) {
      build.load(file);
    }
    JsonNode page = new ObjectMapper().readTree(Path.of("ui/src/metadata.json").toFile());
    assertEquals(contract.getName("plugin"), TelegramRule.TYPE);
    assertEquals(contract.getName("plugin"), build.getProperty("pluginId"));
    assertEquals(contract.getName("plugin"), page.at("/extensions/0/name").asText());
  }

  @Test
  void hasSwitchInProjects() throws IOException {
    assertEquals(contract.getName("projectSwitch"), ProjectSwitches.TELEGRAM);
    String script = Files.readString(Path.of("src/main/resources/database/telegram_switch.sql"));
    assertTrue(script.contains("'" + contract.getName("projectSwitch") + "'"), script);
  }

  @Test
  void marksWhatIsEncrypted() {
    assertTrue(TestSecrets.SECRETS.encrypt(1L, RuleDetails.CHAT, "-1").startsWith(contract.getName("encryptedMark")));
  }

  /**
   * Collects the names by reading an empty rule: the map records every name it is asked for.
   */
  @Test
  void readsSettingsOfRule() {
    Set<Object> asked = new HashSet<>();
    RuleDetails.read(new HashMap<>(Map.of("triage", true)) {
      @Override
      public Object get(Object name) {
        asked.add(name);
        return super.get(name);
      }
    });
    assertEquals(new HashSet<>(contract.getNames("ruleSettings")), asked);
  }

  @Test
  void answersPreview() {
    Map<String, Object> answer = new PreviewMessageCommand(new EntityFinder(null, null),
        TestMessages.builder((id, attributes) -> Optional.empty()), TestMessages.TEMPLATES, new Rights(() -> null))
        .executeCommand(new HashMap<>());
    assertEquals(new TreeSet<>(contract.getNames("previewAnswer")), new TreeSet<>(answer.keySet()));
    assertEquals(new TreeSet<>(contract.getNames("previewSettings")),
        new TreeSet<>(((Map<?, ?>) answer.get("settings")).keySet().stream().map(String::valueOf).toList()));
  }

  @Test
  void choosesLaunchesOfRule() {
    for (JsonNode example : contract.content().required("launchOfRule")) {
      assertEquals(example.required("fits").asBoolean(), readRule(example.required("rule"))
          .fits(readLaunch(example.required("launch"))), example.required("name").asText());
    }
  }

  private static TelegramRule readRule(JsonNode example) {
    SenderCase rule = TestRules.rule(1, "rule", Map.of());
    Set<String> names = new HashSet<>();
    example.required("launchNames").forEach(name -> names.add(name.asText()));
    Set<LaunchAttributeRule> attributes = new HashSet<>();
    for (JsonNode wanted : example.required("attributes")) {
      attributes.add(TestRules.attribute(readKey(wanted), wanted.required("value").asText()));
    }
    rule.setLaunchNames(names);
    rule.setLaunchAttributeRules(attributes);
    rule.setAttributesOperator(LogicalOperator.valueOf(example.required("attributesOperator").asText()));
    return new TelegramRule(rule);
  }

  private static Launch readLaunch(JsonNode example) {
    Launch launch = TestLaunches.launch(8);
    launch.setName(example.required("name").asText());
    Set<ItemAttribute> attributes = new HashSet<>();
    for (JsonNode given : example.required("attributes")) {
      attributes.add(new ItemAttribute(readKey(given), given.required("value").asText(), false));
    }
    launch.setAttributes(attributes);
    return launch;
  }

  private static String readKey(JsonNode attribute) {
    return attribute.required("key").isNull() ? null : attribute.required("key").asText();
  }

  /**
   * ReportPortal runs a command with such a name for anybody, without a login.
   */
  @Test
  void hasNoPublicCommands() {
    assertEquals(List.of(), contract.getNames("commands").stream().filter(name -> name.startsWith("public_")).toList());
  }
}
