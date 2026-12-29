package com.epam.reportportal.extension.telegram;

import com.epam.reportportal.extension.telegram.rule.RuleSecrets;
import org.jasypt.encryption.pbe.StandardPBEStringEncryptor;

/**
 * The encryption with the settings of ReportPortal.
 */
public final class TestSecrets {

  public static final RuleSecrets SECRETS = new RuleSecrets(createEncryptor("the key of ReportPortal"));

  private TestSecrets() {
  }

  public static StandardPBEStringEncryptor createEncryptor(String key) {
    StandardPBEStringEncryptor encryptor = new StandardPBEStringEncryptor();
    encryptor.setPassword(key);
    encryptor.setAlgorithm("PBEWithMD5AndTripleDES");
    return encryptor;
  }
}
