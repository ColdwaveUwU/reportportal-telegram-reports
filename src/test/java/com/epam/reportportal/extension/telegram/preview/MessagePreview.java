package com.epam.reportportal.extension.telegram.preview;

import com.epam.reportportal.extension.telegram.binary.MessageTemplateStore;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison;
import com.epam.reportportal.extension.telegram.comparison.LaunchComparison.FailedTest;
import com.epam.reportportal.extension.telegram.event.launch.resolver.AttachmentResolver;
import com.epam.reportportal.extension.telegram.factory.PropertyCollectorFactory;
import com.epam.reportportal.extension.telegram.sender.TelegramSender;
import com.epam.reportportal.extension.telegram.utils.TelegramHtml;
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
import java.util.stream.Stream;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestTemplate;

/**
 * Shows the messages of the templates {@code preview/*.txt} for the launch of {@code preview/launch.properties}, built by
 * the code of the plugin. With {@code send} it also sends them to the chat of TELEGRAM_CHAT_ID by the bot of TELEGRAM_BOT_KEY.
 */
public final class MessagePreview {

  private MessagePreview() {
  }

  public static void main(String[] args) throws IOException {
    Path folder = Path.of("preview");
    Properties data = new Properties();
    try (Reader reader = Files.newBufferedReader(folder.resolve("launch.properties"))) {
      data.load(reader);
    }
    AttachmentResolver resolver = new AttachmentResolver(new MessageTemplateStore("src/main/resources"),
        new PropertyCollectorFactory(), launchId -> comparison(data));

    Map<String, String> messages = new LinkedHashMap<>();
    try (Stream<Path> templates = Files.list(folder)) {
      for (Path template : templates.filter(file -> file.toString().endsWith(".txt")).sorted().toList()) {
        messages.put(template.getFileName().toString(), message(resolver, data, Files.readString(template)));
      }
    }
    messages.put("default", message(resolver, data, null));

    messages.forEach((name, text) -> System.out.printf("%n===== %s: %s%n%s%n", name, verdict(text), TelegramHtml.toPlainText(text)));
    Path page = Path.of("build", "preview.html");
    Files.createDirectories(page.getParent());
    Files.writeString(page, page(messages));
    System.out.println("\nOpen in a browser: " + page.toAbsolutePath().toUri());
    if (args.length > 0 && "send".equals(args[0])) {
      send(messages);
    }
  }

  private static String message(AttachmentResolver resolver, Properties data, String template) {
    return resolver.resolve(data.getProperty("project"), launch(data), data.getProperty("link"), template).strip();
  }

  private static Optional<LaunchComparison> comparison(Properties data) {
    if (data.getProperty("previous.number") == null) {
      return Optional.empty();
    }
    List<FailedTest> failed = Stream.of(data.getProperty("new.failed", "").split(",")).map(String::strip)
        .filter(name -> !name.isEmpty()).map(name -> new FailedTest(name, "1.2.3")).toList();
    return Optional.of(new LaunchComparison(Long.parseLong(data.getProperty("previous.id", "1")),
        Long.parseLong(data.getProperty("previous.number")), failed, Integer.parseInt(data.getProperty("fixed", "0"))));
  }

  private static Launch launch(Properties data) {
    Launch launch = new Launch(Long.valueOf(data.getProperty("id")));
    launch.setUuid(data.getProperty("uuid"));
    launch.setName(data.getProperty("name"));
    launch.setNumber(Long.valueOf(data.getProperty("number")));
    launch.setDescription(data.getProperty("description"));
    launch.setStatus(StatusEnum.valueOf(data.getProperty("status")));
    launch.setStartTime(Instant.parse(data.getProperty("start")));
    launch.setEndTime(Instant.parse(data.getProperty("end")));
    Set<ItemAttribute> attributes = new HashSet<>();
    Set<Statistics> statistics = new HashSet<>();
    for (String name : data.stringPropertyNames()) {
      if (name.startsWith("attribute.")) {
        attributes.add(new ItemAttribute(name.substring("attribute.".length()), data.getProperty(name), false));
      } else if (name.startsWith("statistics$")) {
        statistics.add(new Statistics(new StatisticsField(name), Integer.parseInt(data.getProperty(name).trim())));
      }
    }
    launch.setAttributes(attributes);
    launch.setStatistics(statistics);
    return launch;
  }

  private static String verdict(String text) {
    List<String> problems = TelegramHtml.findProblems(text);
    return TelegramHtml.toPlainText(text).length() + " characters, "
        + (problems.isEmpty() ? "ok" : "PROBLEMS: " + String.join("; ", problems));
  }

  private static String page(Map<String, String> messages) {
    StringBuilder page = new StringBuilder("""
        <!DOCTYPE html><html><head><meta charset="utf-8"><title>Telegram messages</title><style>
        body{margin:0;padding:24px;background:#c9d8c5;font:15px/1.4 -apple-system,"Segoe UI",Roboto,sans-serif;color:#111}
        main{display:flex;flex-wrap:wrap;gap:24px;align-items:flex-start}
        section{width:400px;max-width:100%}h2{font-size:13px;font-weight:600;margin:0 0 6px}p{font-size:12px;margin:6px 0 0}
        .bubble{background:#fff;border-radius:12px;padding:10px 12px;white-space:pre-wrap;overflow-wrap:anywhere}
        a{color:#1a6fb5}code,pre{font-family:ui-monospace,Menlo,monospace;font-size:13px}
        blockquote{margin:0;padding-left:8px;border-left:3px solid #1a6fb5}
        </style></head><body><main>""");
    messages.forEach((name, text) -> page.append("<section><h2>").append(name).append("</h2><div class=\"bubble\">")
        .append(text).append("</div><p>").append(verdict(text).replace("&", "&amp;").replace("<", "&lt;"))
        .append("</p></section>"));
    return page.append("</main></body></html>").toString();
  }

  private static void send(Map<String, String> messages) {
    String key = System.getenv("TELEGRAM_BOT_KEY");
    String chat = System.getenv("TELEGRAM_CHAT_ID");
    if (key == null || key.isBlank() || chat == null || chat.isBlank()) {
      System.out.println("Not sent: set TELEGRAM_BOT_KEY and TELEGRAM_CHAT_ID");
      return;
    }
    TelegramSender telegram = new TelegramSender(null, new RestTemplate());
    messages.forEach((name, text) -> {
      try {
        telegram.sendMessage(key.trim(), Long.valueOf(chat.trim()), text);
        System.out.println("Sent: " + name);
      } catch (RestClientResponseException e) {
        System.out.println("Rejected: " + name + " " + e.getResponseBodyAsString());
      } catch (Exception e) {
        System.out.println("Not sent: " + name + ", " + e.getClass().getSimpleName());
      }
    });
  }
}
