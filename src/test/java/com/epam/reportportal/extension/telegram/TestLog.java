package com.epam.reportportal.extension.telegram;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.AppenderBase;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Stream;
import org.slf4j.LoggerFactory;

/**
 * Collects the log of the given classes at every level until it is closed.
 */
public class TestLog implements AutoCloseable {

  private final List<ILoggingEvent> events = new CopyOnWriteArrayList<>();
  private final Map<Logger, Optional<Level>> levels = new HashMap<>();
  private final AppenderBase<ILoggingEvent> appender = new AppenderBase<>() {
    @Override
    protected void append(ILoggingEvent event) {
      events.add(event);
    }
  };

  public TestLog(Class<?>... sources) {
    this(Stream.of(sources).map(Class::getName).toArray(String[]::new));
  }

  public TestLog(String... names) {
    List<Logger> loggers = Stream.of(names).map(name -> (Logger) LoggerFactory.getLogger(name)).toList();
    appender.start();
    loggers.forEach(logger -> {
      levels.put(logger, Optional.ofNullable(logger.getLevel()));
      logger.setLevel(Level.TRACE);
      logger.addAppender(appender);
    });
  }

  public List<String> getMessages() {
    return events.stream().map(ILoggingEvent::getFormattedMessage).toList();
  }

  public List<String> getMessages(Level level) {
    return events.stream().filter(event -> event.getLevel() == level).map(ILoggingEvent::getFormattedMessage).toList();
  }

  @Override
  public void close() {
    levels.forEach((logger, level) -> {
      logger.detachAppender(appender);
      logger.setLevel(level.orElse(null));
    });
  }
}
