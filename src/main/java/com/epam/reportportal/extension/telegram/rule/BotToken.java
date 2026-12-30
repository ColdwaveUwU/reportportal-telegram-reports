package com.epam.reportportal.extension.telegram.rule;

import java.util.regex.Pattern;
import org.apache.commons.lang3.StringUtils;

/**
 * The parts of a bot token: the id of the bot, a colon and the key. The key is a secret, the id is not.
 */
public final class BotToken {

  public static final String MISTAKE = "The bot token is wrong: it has to be a number, a colon and a key of letters, "
      + "digits, _ and -. Copy it again from BotFather";

  /**
   * A token becomes a part of the address of a request. With other characters it could lead to another place of the server.
   * Telegram gives keys of 35 characters.
   */
  private static final Pattern FORM = Pattern.compile("[0-9]{1,20}:[A-Za-z0-9_-]{1,200}");

  private BotToken() {
  }

  public static boolean isRight(String token) {
    return FORM.matcher(token).matches();
  }

  /**
   * @return the id of the bot: a new token of the same bot has it too
   */
  public static String getId(String token) {
    return StringUtils.substringBefore(token, ":");
  }

  public static String getKey(String token) {
    return StringUtils.substringAfter(token, ":");
  }
}
