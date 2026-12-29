package com.epam.reportportal.extension.telegram.launch;

import com.epam.ta.reportportal.entity.enums.LaunchModeEnum;
import com.epam.ta.reportportal.entity.enums.StatusEnum;
import com.epam.ta.reportportal.entity.launch.Launch;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * One end of a launch that the messages are about. After a rerun the launch has a new end and new messages.
 */
public record FinishedLaunch(Long projectId, Long id, Instant end) {

  /**
   * Why the messages about this end must not be sent any more.
   */
  public enum Change {
    /**
     * The plugin does not report launches in the debug mode.
     */
    MOVED_TO_DEBUG_MODE,
    /**
     * The launch is running again and half of its results are gone, or it already has a new end.
     */
    RUN_AGAIN
  }

  public static FinishedLaunch of(Launch launch) {
    return new FinishedLaunch(launch.getProjectId(), launch.getId(), launch.getEndTime());
  }

  /**
   * @param now the same launch, just read from the database
   */
  public Optional<Change> findChange(Launch now) {
    if (now.getMode() == LaunchModeEnum.DEBUG) {
      return Optional.of(Change.MOVED_TO_DEBUG_MODE);
    }
    boolean isRunAgain = now.getStatus() == StatusEnum.IN_PROGRESS || !Objects.equals(now.getEndTime(), end);
    return isRunAgain ? Optional.of(Change.RUN_AGAIN) : Optional.empty();
  }
}
