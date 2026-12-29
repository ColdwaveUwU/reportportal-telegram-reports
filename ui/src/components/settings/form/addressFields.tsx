import common from '../../common/common.scss';
import { NAME_LIMIT } from '../../rules/rule';
import { isEncrypted } from '../../rules/ruleSettings';
import { Portal } from '../../types';
import { TextField } from '../controls/textField';
import shared from '../shared.scss';
import styles from './form.scss';
import { RuleForm } from './useRuleForm';

interface TokenFieldProps {
  lib: Portal['lib'];
  form: Pick<RuleForm, 'saved' | 'details' | 'mistakes' | 'changeDetails'>;
  /** The rule that the bot token was copied from. It is empty if the token was not copied. */
  tokenSource: string;
}

const TokenField = ({ lib, form, tokenSource }: TokenFieldProps) => {
  const { useState } = lib.React;
  const [isShown, setShown] = useState(false);
  const { apiKey = '' } = form.details;
  const { apiKey: saved } = form.saved.ruleDetails;
  /** A saved token is encrypted and never shown. It is kept until the user types a new one. */
  const encrypted = isEncrypted(saved) ? saved : '';
  return (
    <TextField
      id="telegram-token"
      label="Bot token"
      value={isEncrypted(apiKey) ? '' : apiKey}
      mistake={form.mistakes.apiKey}
      input={{
        type: isShown ? 'text' : 'password',
        autoComplete: 'new-password',
        placeholder: encrypted && 'Saved; type to replace it',
      }}
      onChange={(value) => form.changeDetails({ apiKey: value || encrypted })}
    >
      {!isEncrypted(apiKey) && (
        <button type="button" className={shared.link} onClick={() => setShown(!isShown)}>
          {isShown ? 'Hide' : 'Show'}
        </button>
      )}
      {tokenSource && apiKey && apiKey === saved && (
        <p className={common.note}>Taken from the rule “{tokenSource}”</p>
      )}
    </TextField>
  );
};

interface AddressFieldsProps extends TokenFieldProps {
  form: TokenFieldProps['form'] & Pick<RuleForm, 'rule' | 'change'>;
}

/** The name, the chat and the bot token. */
export const AddressFields = ({ lib, form, tokenSource }: AddressFieldsProps) => (
  <>
    <TextField
      id="telegram-name"
      label="Name"
      value={form.rule.ruleName}
      mistake={form.mistakes.ruleName}
      input={{ maxLength: NAME_LIMIT }}
      onChange={(ruleName) => form.change({ ruleName })}
    />
    <div className={styles.pair}>
      <TextField
        id="telegram-chat"
        label="Chat"
        value={form.details.chatId || ''}
        mistake={form.mistakes.chatId}
        onChange={(chatId) => form.changeDetails({ chatId })}
      />
      <TokenField lib={lib} form={form} tokenSource={tokenSource} />
    </div>
  </>
);
