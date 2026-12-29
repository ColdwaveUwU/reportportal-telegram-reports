package com.epam.reportportal.extension.telegram.preview;

import com.epam.reportportal.extension.telegram.TestMessages;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison.FailedTest;
import com.epam.reportportal.extension.telegram.launch.ReportedLaunch;
import com.epam.reportportal.extension.telegram.message.LaunchMessage;
import com.epam.reportportal.extension.telegram.message.MessageBuilder;
import com.epam.reportportal.extension.telegram.rule.RuleDetails;
import com.epam.reportportal.extension.telegram.rule.RuleSettings.Address;
import com.epam.reportportal.extension.telegram.sender.NotSentException;
import com.epam.reportportal.extension.telegram.sender.TelegramApi;
import com.epam.reportportal.extension.telegram.template.TelegramHtml;
import com.epam.ta.reportportal.entity.ItemAttribute;
import com.epam.ta.reportportal.entity.enums.StatusEnum;
import com.epam.ta.reportportal.entity.launch.Launch;
import com.epam.ta.reportportal.entity.statistics.Statistics;
import com.epam.ta.reportportal.entity.statistics.StatisticsField;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

/**
 * Shows the messages of your own templates for an example launch.
 *
 * <p>The templates {@code *.txt} and the file {@code launch.properties} are read from the folder {@code preview}, which is
 * not in Git. Without this folder the example from the test resources is used. With {@code send} the messages also go to the
 * chat TELEGRAM_CHAT_ID by the bot TELEGRAM_BOT_KEY.
 */
public final class MessagePreview {

  private MessagePreview() {
  }

  public static void main(String[] args) throws IOException {
    Path own = Path.of("preview");
    Path folder = Files.exists(own.resolve("launch.properties")) ? own : Path.of("src/test/resources/preview");
    Properties data = new Properties();
    try (Reader reader = Files.newBufferedReader(folder.resolve("launch.properties"))) {
      data.load(reader);
    }
    MessageBuilder builder = TestMessages.builder((launchId, attributes) -> comparison(data));

    Map<String, LaunchMessage> messages = new LinkedHashMap<>();
    try (Stream<Path> templates = Files.list(folder)) {
      for (Path template : templates.filter(file -> file.toString().endsWith(".txt")).sorted().toList()) {
        messages.put(template.getFileName().toString(), message(builder, data, Files.readString(template)));
      }
    }
    messages.put("default", message(builder, data, null));

    messages.forEach((name, message) -> System.out.printf("%n===== %s: %s%n%s%n", name, verdict(message),
        TelegramHtml.toPlainText(message.text())));
    Path page = Path.of("build", "preview.html");
    Files.createDirectories(page.getParent());
    Files.writeString(page, page(messages));
    System.out.println("\nOpen in a browser: " + page.toAbsolutePath().toUri());
    if (args.length > 0 && "send".equals(args[0])) {
      send(messages);
    }
  }

  private static LaunchMessage message(MessageBuilder builder, Properties data, String template) {
    return builder.build(new ReportedLaunch(data.getProperty("project"), launch(data, ""), data.getProperty("link")),
        RuleDetails.read(Map.of()).content().withTemplate(template));
  }

  private static Optional<LaunchComparison> comparison(Properties data) {
    if (data.getProperty("previous.number") == null) {
      return Optional.empty();
    }
    List<FailedTest> failed = Stream.of(data.getProperty("new.failed", "").split(",")).map(String::strip)
        .filter(name -> !name.isEmpty()).map(name -> new FailedTest(name, "1.2.3")).toList();
    return Optional.of(new LaunchComparison(launch(data, "previous."), failed,
        Integer.parseInt(data.getProperty("fixed", "0"))));
  }

  /**
   * @param prefix the prefix of the properties of the previous launch. A missing property is taken from the launch itself
   */
  private static Launch launch(Properties data, String prefix) {
    UnaryOperator<String> get = name -> data.getProperty(prefix + name, data.getProperty(name));
    Launch launch = new Launch(Long.valueOf(get.apply("id")));
    launch.setUuid(get.apply("uuid"));
    launch.setName(get.apply("name"));
    launch.setNumber(Long.valueOf(get.apply("number")));
    launch.setDescription(get.apply("description"));
    launch.setStatus(StatusEnum.valueOf(get.apply("status")));
    launch.setStartTime(Instant.parse(get.apply("start")));
    launch.setEndTime(Instant.parse(get.apply("end")));
    Set<ItemAttribute> attributes = new HashSet<>();
    Set<Statistics> statistics = new HashSet<>();
    for (String name : data.stringPropertyNames()) {
      if (name.startsWith("attribute.")) {
        attributes.add(new ItemAttribute(name.substring("attribute.".length()), get.apply(name), false));
      } else if (name.startsWith("statistics$")) {
        statistics.add(new Statistics(new StatisticsField(name), Integer.parseInt(get.apply(name).trim())));
      }
    }
    launch.setAttributes(attributes);
    launch.setStatistics(statistics);
    return launch;
  }

  private static String verdict(LaunchMessage message) {
    return TelegramHtml.toPlainText(message.text()).length() + " characters, "
        + (message.problems().isEmpty() ? "ok" : "PROBLEMS: " + String.join("; ", message.problems()));
  }

  private static String page(Map<String, LaunchMessage> messages) {
    StringBuilder page = new StringBuilder("""
        <!DOCTYPE html><html><head><meta charset="utf-8"><title>Telegram messages</title><style>
        body{margin:0;padding:24px;background:#c9d8c5;font:15px/1.4 -apple-system,"Segoe UI",Roboto,sans-serif;color:#111}
        main{display:flex;flex-wrap:wrap;gap:24px;align-items:flex-start}
        section{width:400px;max-width:100%}h2{font-size:13px;font-weight:600;margin:0 0 6px}p{font-size:12px;margin:6px 0 0}
        .bubble{background:#fff;border-radius:12px;padding:10px 12px;white-space:pre-wrap;overflow-wrap:anywhere}
        a{color:#1a6fb5}code,pre{font-family:ui-monospace,Menlo,monospace;font-size:13px}
        blockquote{margin:0;padding-left:8px;border-left:3px solid #1a6fb5}
        </style></head><body><main>""");
    messages.forEach((name, message) -> page.append("<section><h2>").append(name).append("</h2><div class=\"bubble\">")
        .append(message.text()).append("</div><p>").append(TelegramHtml.escape(verdict(message)))
        .append("</p></section>"));
    return page.append("</main></body></html>").toString();
  }

  private static void send(Map<String, LaunchMessage> messages) {
    String key = System.getenv("TELEGRAM_BOT_KEY");
    String chat = System.getenv("TELEGRAM_CHAT_ID");
    if (key == null || key.isBlank() || chat == null || chat.isBlank()) {
      System.out.println("Not sent: set TELEGRAM_BOT_KEY and TELEGRAM_CHAT_ID");
      return;
    }
    TelegramApi telegram = new TelegramApi(new SimpleClientHttpRequestFactory(), "https://api.telegram.org");
    messages.forEach((name, message) -> {
      try {
        telegram.sendMessage(new Address(chat.trim(), key.trim()), message.text(), Map.of());
        System.out.println("Sent: " + name);
      } catch (NotSentException e) {
        System.out.println("Not sent: " + name + ", " + e.getMessage());
      }
    });
  }
}
