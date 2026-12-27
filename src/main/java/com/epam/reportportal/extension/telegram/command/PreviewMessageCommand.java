package com.epam.reportportal.extension.telegram.command;

import com.epam.reportportal.extension.CommonPluginCommand;
import com.epam.reportportal.extension.telegram.event.launch.resolver.AttachmentResolver;
import com.epam.reportportal.extension.telegram.utils.TelegramHtml;
import com.epam.reportportal.rules.exception.ErrorType;
import com.epam.reportportal.rules.exception.ReportPortalException;
import com.epam.ta.reportportal.entity.launch.Launch;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import org.apache.commons.lang3.math.NumberUtils;

/**
 * Builds the message of a template for a launch without sending it. The project comes from ReportPortal, which has checked
 * that the user is in it; a launch of another project is reported as not found.
 */
public class PreviewMessageCommand implements CommonPluginCommand<Map<String, Object>> {

  public static final String NAME = "previewMessage";

  private final Function<Long, Optional<Launch>> launches;
  private final Supplier<AttachmentResolver> attachmentResolver;

  public PreviewMessageCommand(Function<Long, Optional<Launch>> launches,
      Supplier<AttachmentResolver> attachmentResolver) {
    this.launches = launches;
    this.attachmentResolver = attachmentResolver;
  }

  @Override
  public String getName() {
    return NAME;
  }

  /**
   * @param params {@code launchId}, {@code template}, {@code launchLink} of the user and the project of ReportPortal
   */
  @Override
  public Map<String, Object> executeCommand(Map<String, Object> params) {
    long launchId = NumberUtils.toLong(String.valueOf(params.get("launchId")));
    Launch launch = launches.apply(launchId)
        .filter(found -> Objects.equals(found.getProjectId(), params.get("projectId")))
        .orElseThrow(() -> new ReportPortalException(ErrorType.LAUNCH_NOT_FOUND, launchId));
    String template = Objects.toString(params.get("template"), "");
    String message = attachmentResolver.get().resolve(String.valueOf(params.get("projectName")), launch,
        Objects.toString(params.get("launchLink"), ""), template).strip();
    return Map.of("message", message, "length", TelegramHtml.toPlainText(message).length(), "problems",
        TelegramHtml.findProblems(message), "notes",
        attachmentResolver.get().explainMissingComparison(launch, template).stream().toList());
  }
}
