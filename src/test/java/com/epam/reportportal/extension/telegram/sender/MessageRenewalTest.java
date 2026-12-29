package com.epam.reportportal.extension.telegram.sender;

import static com.epam.reportportal.extension.telegram.TestRepositories.repository;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.epam.reportportal.extension.telegram.TestLaunches;
import com.epam.reportportal.extension.telegram.TestMessages;
import com.epam.reportportal.extension.telegram.TestRules;
import com.epam.reportportal.extension.telegram.TestSecrets;
import com.epam.reportportal.extension.telegram.TestTransactions;
import com.epam.reportportal.extension.telegram.launch.EntityFinder;
import com.epam.reportportal.extension.telegram.launch.FinishedLaunch;
import com.epam.ta.reportportal.dao.LaunchRepository;
import com.epam.ta.reportportal.dao.ProjectRepository;
import com.epam.ta.reportportal.entity.launch.Launch;
import com.epam.ta.reportportal.entity.project.Project;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class MessageRenewalTest {

  @Test
  void takesRuleOfProjectOfMessage() {
    Project project = new Project(3L, "demo");
    project.setSenderCases(Set.of(TestRules.rule(7, "new name", Map.of("automatic", true,
        "chatId", "-2", "apiKey", "2:key"))));
    TestRules.setSwitches(project, Map.of("notifications.enabled", "true"));
    Launch launch = TestLaunches.launch(5);
    launch.setProjectId(3L);
    TelegramMessage old = TestMessages.message("nightly", Map.of("chatId", "-1"), "text");
    TelegramMessage message = new TelegramMessage(FinishedLaunch.of(launch), old.ruleId(), old.rule(),
        old.settings(), "text");

    EntityFinder entities = new EntityFinder(repository(ProjectRepository.class, Map.of(3L, project)::get),
        repository(LaunchRepository.class, Map.of(5L, launch)::get));
    MessageRenewal renewal = new MessageRenewal(entities, new RuleAddresses(TestSecrets.SECRETS), new TestTransactions());
    TelegramMessage renewed = renewal.renew(message).orElseThrow();
    assertEquals("new name -2 2:key text", renewed.rule() + " " + renewed.settings().address().chat() + " "
        + renewed.settings().address().token() + " " + renewed.text());
    assertEquals(message.launch(), renewed.launch());

    launch.setEndTime(launch.getEndTime().plusSeconds(1));
    assertEquals(Optional.empty(), renewal.renew(message));
  }
}
