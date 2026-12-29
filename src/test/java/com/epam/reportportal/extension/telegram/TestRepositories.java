package com.epam.reportportal.extension.telegram;

import java.lang.reflect.Proxy;
import java.util.Optional;
import java.util.function.Function;

/**
 * Repositories of ReportPortal without a database.
 */
public final class TestRepositories {

  private TestRepositories() {
  }

  /**
   * Answers a call of a repository method.
   */
  public interface Answer {

    Object get(String method, Object[] arguments);
  }

  /**
   * @param entities returns an entity by its id, or null
   */
  public static <T> T repository(Class<T> type, Function<Long, ?> entities) {
    return repository(type, (method, arguments) ->
        "findById".equals(method) ? Optional.ofNullable(entities.apply((Long) arguments[0])) : null);
  }

  /**
   * Spring calls {@code hashCode}, {@code equals} and {@code toString} of a bean, so they are answered here.
   */
  public static <T> T repository(Class<T> type, Answer answer) {
    return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, arguments) ->
        switch (method.getName()) {
          case "hashCode" -> System.identityHashCode(proxy);
          case "equals" -> proxy == arguments[0];
          case "toString" -> type.getSimpleName();
          default -> answer.get(method.getName(), arguments);
        }));
  }
}
