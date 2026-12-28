package com.epam.reportportal.extension.telegram.rule;

import com.epam.reportportal.extension.telegram.utils.MemoizingSupplier;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import javax.crypto.spec.SecretKeySpec;
import javax.sql.DataSource;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.lang3.StringUtils;
import org.jasypt.encryption.StringEncryptor;
import org.jasypt.exceptions.EncryptionOperationNotPossibleException;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.crypto.encrypt.AesBytesEncryptor;
import org.springframework.security.crypto.encrypt.AesBytesEncryptor.CipherAlgorithm;
import org.springframework.security.crypto.encrypt.BytesEncryptor;
import org.springframework.security.crypto.keygen.KeyGenerators;

/**
 * Hides the bot token and the chat of a rule. ReportPortal gives the details of a rule to every user of the project, so
 * these two are kept encrypted. An encrypted value is good only for the field and the project it was made for. Otherwise a
 * token put in the place of a chat would be shown as a chat is, and a bot would send for another project.
 *
 * <p>The encryptor of ReportPortal is only the source of the key. It does not notice that a value has been changed, and by
 * the answers to changed values one could find out what is in them.
 */
public class RuleSecrets {

  public static final String TOKEN = "apiKey";
  public static final String CHAT = "chatId";

  private static final String MARK = "enc:";

  private static final int IV_LENGTH = 16;

  /**
   * How many constants are tried for a key: about one of 256 gives it.
   */
  private static final int CONSTANTS = 10_000;

  private static final Map<String, String> NAMES = Map.of(TOKEN, "bot token", CHAT, "chat");

  private static final String VALUE = "rule_details #>> ARRAY['options', CAST(:field AS text)]";
  private static final String PLAIN = "SELECT id, project_id, " + VALUE + " AS value FROM sender_case "
      + "WHERE rule_type = 'telegram' AND " + VALUE + " <> '' AND " + VALUE + " NOT LIKE :hidden";
  private static final String HIDE = "UPDATE sender_case SET rule_details = jsonb_set(rule_details, "
      + "ARRAY['options', CAST(:field AS text)], to_jsonb(CAST(:hidden AS text))) WHERE id = :id AND " + VALUE + " = :value";

  private final Supplier<BytesEncryptor> encryptor;

  /**
   * The value was encrypted by another key, or for another project or field, or it has been changed. Which of these, is not
   * told.
   */
  public static class UnreadableException extends RuntimeException {

    private UnreadableException(String field) {
      super("The " + NAMES.get(field) + " of the rule cannot be read: enter it again in Project Settings - Telegram");
    }
  }

  /**
   * @param source the encryptor ReportPortal has for the passwords of its integrations
   */
  public RuleSecrets(StringEncryptor source) {
    encryptor = new MemoizingSupplier<>(() -> new AesBytesEncryptor(new SecretKeySpec(createKey(source), "AES"),
        KeyGenerators.secureRandom(IV_LENGTH), CipherAlgorithm.GCM));
  }

  /**
   * ReportPortal gives its encryptor and not the key, so the key here is made of what this encryptor reads in a constant. It
   * refuses the constants that do not end as an encrypted text does.
   */
  private static byte[] createKey(StringEncryptor source) {
    for (int number = 0; number < CONSTANTS; number++) {
      Optional<String> text = read(source, DigestUtils.sha512Hex("telegram rules " + number));
      if (text.isPresent()) {
        return DigestUtils.sha256(text.get());
      }
    }
    throw new IllegalStateException("The encryptor of ReportPortal gives no key");
  }

  /**
   * @return only the letters every version of Java reads in the same way, as the text is a random one
   */
  private static Optional<String> read(StringEncryptor source, String constant) {
    try {
      return Optional.of(source.decrypt(constant).replaceAll("[^\\p{ASCII}]", ""));
    } catch (EncryptionOperationNotPossibleException e) {
      return Optional.empty();
    }
  }

  /**
   * @param field {@link #TOKEN} or {@link #CHAT}
   * @return the encrypted value; one that is encrypted already stays
   * @throws UnreadableException when it is encrypted, but not for this place
   */
  public String hide(Long projectId, String field, String value) {
    String text = value.strip();
    if (text.isEmpty()) {
      return "";
    }
    if (isHidden(text)) {
      show(projectId, field, text);
      return text;
    }
    byte[] hidden = encryptor.get().encrypt((getPlace(projectId, field) + text).getBytes(StandardCharsets.UTF_8));
    return MARK + Base64.getEncoder().encodeToString(hidden);
  }

  /**
   * @return the value itself; one that is not encrypted stays, so a rule made through the API works as well
   * @throws UnreadableException when it is not encrypted for this place
   */
  public String show(Long projectId, String field, String value) {
    if (!isHidden(value)) {
      return value;
    }
    String place = getPlace(projectId, field);
    String text = decrypt(StringUtils.removeStart(value, MARK));
    if (!text.startsWith(place)) {
      throw new UnreadableException(field);
    }
    return StringUtils.removeStart(text, place);
  }

  /**
   * @return the settings to send by; they are not to be logged or given away
   */
  public RuleSettings show(Long projectId, RuleSettings settings) {
    String token = show(projectId, TOKEN, settings.apiKey());
    return settings.withAddress(show(projectId, CHAT, settings.chatId()), token);
  }

  /**
   * Encrypts what is in the rules as plain text: those saved by an earlier version or through the API. Several servers may
   * do it at once, and a rule that is changed meanwhile is not touched.
   *
   * @return how many values were plain text
   */
  public int hideInSavedRules(DataSource dataSource) {
    NamedParameterJdbcTemplate database = new NamedParameterJdbcTemplate(dataSource);
    int hidden = 0;
    for (String field : List.of(TOKEN, CHAT)) {
      List<SavedValue> plain = database.query(PLAIN, Map.of("field", field, "hidden", MARK + "%"), (row, index) ->
          new SavedValue(row.getLong("id"), row.getLong("project_id"), row.getString("value")));
      for (SavedValue saved : plain) {
        if (!isHidden(saved.value().strip())) {
          hidden += database.update(HIDE, Map.of("field", field, "id", saved.ruleId(), "value", saved.value(),
              "hidden", hide(saved.projectId(), field, saved.value())));
        }
      }
    }
    return hidden;
  }

  private static boolean isHidden(String value) {
    return value.startsWith(MARK);
  }

  private static String getPlace(Long projectId, String field) {
    return field + " " + projectId + " ";
  }

  private String decrypt(String text) {
    BytesEncryptor current = encryptor.get();
    try {
      return new String(current.decrypt(Base64.getDecoder().decode(text)), StandardCharsets.UTF_8);
    } catch (RuntimeException e) {
      return "";
    }
  }

  private record SavedValue(long ruleId, long projectId, String value) {

  }
}
