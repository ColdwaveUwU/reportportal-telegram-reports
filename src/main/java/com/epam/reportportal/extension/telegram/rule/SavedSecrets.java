package com.epam.reportportal.extension.telegram.rule;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/**
 * Encrypts plain tokens and chats in the saved rules. Such rules are created through the API or are older than the
 * encryption.
 */
public class SavedSecrets {

  private static final String VALUE = "rule_details #>> ARRAY['options', CAST(:field AS text)]";
  private static final String PLAIN = "SELECT id, project_id, " + VALUE + " AS value FROM sender_case "
      + "WHERE rule_type = :type AND " + VALUE + " <> '' AND " + VALUE + " NOT LIKE :encrypted";
  private static final String ENCRYPT = "UPDATE sender_case SET rule_details = jsonb_set(rule_details, "
      + "ARRAY['options', CAST(:field AS text)], to_jsonb(CAST(:encrypted AS text))) WHERE id = :id AND " + VALUE
      + " = :value";

  /**
   * ReportPortal may keep the saved rule in the activity of the project too, and the plugin does not change that.
   */
  private static final String ADVICE = "The bot token of rule {} in project {} was saved as plain text. It is encrypted "
      + "now, but the users of the project could read it and may still find it in the activity of the project: send "
      + "/revoke to BotFather and enter the new token";
  private static final Logger LOGGER = LoggerFactory.getLogger(SavedSecrets.class);

  private final RuleSecrets secrets;
  private final NamedParameterJdbcTemplate database;

  private record SavedValue(long ruleId, long projectId, String field, String value) {

    /**
     * The value is not encrypted yet, so it is left out.
     */
    @Override
    public String toString() {
      return field + " of rule " + ruleId;
    }
  }

  public SavedSecrets(RuleSecrets secrets, DataSource dataSource) {
    this.secrets = secrets;
    this.database = new NamedParameterJdbcTemplate(dataSource);
  }

  /**
   * Several servers may do this at the same time. A value that has changed meanwhile is left alone.
   *
   * @return the number of encrypted values
   */
  public int encrypt() {
    return Stream.of(RuleDetails.TOKEN, RuleDetails.CHAT).flatMap(field -> findPlain(field).stream())
        .mapToInt(this::encrypt).sum();
  }

  private List<SavedValue> findPlain(String field) {
    Map<String, Object> parameters = Map.of("type", TelegramRule.TYPE, "field", field, "encrypted", RuleSecrets.MARK + "%");
    return database.query(PLAIN, parameters, (row, index) -> new SavedValue(row.getLong("id"), row.getLong("project_id"),
        field, row.getString("value")));
  }

  /**
   * Checks the value again: the query misses an encrypted value that has spaces before the mark.
   *
   * @return 1, or 0 when the value is already encrypted or has changed
   */
  private int encrypt(SavedValue saved) {
    if (RuleSecrets.isEncrypted(saved.value().strip())) {
      return 0;
    }
    int changed = database.update(ENCRYPT, Map.of("field", saved.field(), "id", saved.ruleId(), "value", saved.value(),
        "encrypted", secrets.encrypt(saved.projectId(), saved.field(), saved.value())));
    if (changed > 0 && RuleDetails.TOKEN.equals(saved.field())) {
      LOGGER.warn(ADVICE, saved.ruleId(), saved.projectId());
    }
    return changed;
  }
}
