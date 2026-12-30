package com.epam.reportportal.extension.telegram.rule;

import static com.epam.reportportal.extension.telegram.rule.RuleDetails.CHAT;
import static com.epam.reportportal.extension.telegram.rule.RuleDetails.TOKEN;

import com.epam.reportportal.extension.telegram.rule.RuleSettings.Address;
import com.google.common.base.Suppliers;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import javax.crypto.spec.SecretKeySpec;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.codec.digest.HmacAlgorithms;
import org.apache.commons.codec.digest.HmacUtils;
import org.apache.commons.lang3.StringUtils;
import org.jasypt.encryption.StringEncryptor;
import org.jasypt.exceptions.EncryptionOperationNotPossibleException;
import org.springframework.security.crypto.encrypt.AesBytesEncryptor;
import org.springframework.security.crypto.encrypt.AesBytesEncryptor.CipherAlgorithm;
import org.springframework.security.crypto.encrypt.BytesEncryptor;
import org.springframework.security.crypto.keygen.KeyGenerators;

/**
 * Encrypts and decrypts the bot token and the chat of a rule. ReportPortal gives the details of a rule to every user of the
 * project, so these two values are stored encrypted.
 *
 * <p>An encrypted value is valid only for its field and its project. Otherwise a user could put an encrypted token into the
 * chat field and read it there, or use the bot of another project.
 *
 * <p>The encryptor of ReportPortal is only a source of the key. It does not detect a changed value, so an attacker could
 * learn the text from its answers to changed values.
 */
public class RuleSecrets {

  static final String MARK = "enc:";

  private static final int IV_LENGTH = 16;

  /**
   * How many constants to try for the key. About one of 256 constants works.
   */
  private static final int CONSTANTS = 10_000;

  private static final Map<String, String> NAMES = Map.of(TOKEN, "bot token", CHAT, "chat");

  private final Supplier<byte[]> key;
  private final Supplier<BytesEncryptor> encryptor;

  /**
   * The value cannot be decrypted: it has another key, belongs to another project or field, or was changed. The error does
   * not say which of these is true.
   */
  public static class UnreadableException extends RuntimeException {

    private UnreadableException(String field) {
      super("The " + NAMES.get(field) + " of the rule cannot be read: enter it again in Project Settings - Telegram");
    }
  }

  /**
   * @param source the encryptor that ReportPortal uses for the passwords of integrations
   */
  public RuleSecrets(StringEncryptor source) {
    key = Suppliers.memoize(() -> createKey(source));
    encryptor = Suppliers.memoize(() -> new AesBytesEncryptor(new SecretKeySpec(key.get(), "AES"),
        KeyGenerators.secureRandom(IV_LENGTH), CipherAlgorithm.GCM));
  }

  /**
   * Makes a key from the encryptor of ReportPortal, which does not give its own key. The encryptor decrypts a constant, and
   * the result is the source of the key. It refuses most constants, because their padding is wrong.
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
   * @return only the ASCII characters: the decrypted text is random, and versions of Java may read other letters in
   *     different ways
   */
  private static Optional<String> read(StringEncryptor source, String constant) {
    try {
      return Optional.of(source.decrypt(constant).replaceAll("[^\\p{ASCII}]", ""));
    } catch (EncryptionOperationNotPossibleException e) {
      return Optional.empty();
    }
  }

  /**
   * @param field {@link RuleDetails#TOKEN} or {@link RuleDetails#CHAT}
   * @return the encrypted value; an already encrypted value stays the same
   * @throws UnreadableException when the value is encrypted for another field, project or key
   */
  public String encrypt(Long projectId, String field, String value) {
    String text = value.strip();
    if (text.isEmpty()) {
      return "";
    }
    if (isEncrypted(text)) {
      decrypt(projectId, field, text);
      return text;
    }
    byte[] encrypted = encryptor.get().encrypt((getPlace(projectId, field) + text).getBytes(StandardCharsets.UTF_8));
    return MARK + Base64.getEncoder().encodeToString(encrypted);
  }

  /**
   * @return the decrypted value; a plain value stays the same, so a rule created through the API works too
   * @throws UnreadableException when the value is encrypted for another field, project or key
   */
  public String decrypt(Long projectId, String field, String value) {
    if (!isEncrypted(value)) {
      return value;
    }
    String place = getPlace(projectId, field);
    String text = decode(StringUtils.removeStart(value, MARK));
    if (!text.startsWith(place)) {
      throw new UnreadableException(field);
    }
    return StringUtils.removeStart(text, place);
  }

  /**
   * @return the decrypted address; never log it or show it to a user
   */
  public Address decrypt(Long projectId, Address address) {
    String token = decrypt(projectId, TOKEN, address.token());
    return new Address(decrypt(projectId, CHAT, address.chat()), token);
  }

  /**
   * Makes a mark of a text that can be compared but not read. Without the key nobody can find the text by trying all the
   * possible ones. All the servers of ReportPortal make the same mark.
   */
  public String createMark(String text) {
    byte[] own = new HmacUtils(HmacAlgorithms.HMAC_SHA_256, key.get()).hmac("telegram marks");
    return new HmacUtils(HmacAlgorithms.HMAC_SHA_256, own).hmacHex(text);
  }

  public static boolean isEncrypted(String value) {
    return value.startsWith(MARK);
  }

  private static String getPlace(Long projectId, String field) {
    return field + " " + projectId + " ";
  }

  private String decode(String text) {
    BytesEncryptor current = encryptor.get();
    try {
      return new String(current.decrypt(Base64.getDecoder().decode(text)), StandardCharsets.UTF_8);
    } catch (RuntimeException e) {
      return "";
    }
  }
}
