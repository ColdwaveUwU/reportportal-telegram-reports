import common from '../../common/common.scss';
import { NAME_LIMIT } from '../../rules/rule';
import { isEncrypted } from '../../rules/ruleSettings';
import { Portal } from '../../types';
import { TextField } from '../controls/textField';
import shared from '../shared.scss';
import styles from './form.scss';
import { RuleForm } from './useRuleForm';

const GUIDE = 'https://coldwaveuwu.github.io/reportportal-telegram-reports/';

interface HelpProps {
  id: string;
  text: string;
  /** The part of the guide to open. */
  part: string;
  link: string;
}

/** Tells where to get a value. The text goes before the link to the guide. */
const Help = ({ id, text, part, link }: HelpProps) => (
  <p id={id} className={common.note}>
    {text}{' '}
    <a href={`${GUIDE}#${part}`} target="_blank" rel="noopener noreferrer">
      {link}
    </a>
  </p>
);

interface TokenFieldProps {
  lib: Portal['lib'];
  form: Pick<RuleForm, 'saved' | 'details' | 'mistakes' | 'changeDetails'>;
  /** The rule that the bot token was copied from. It is empty if the token was not copied. */
  tokenSource: string;
}

const TokenField = ({ lib, form, tokenSource }: TokenFieldProps) => {
  const { useEffect, useState } = lib.React;
  const [isShown, setShown] = useState(false);
  const { apiKey = '' } = form.details;
  const { apiKey: saved } = form.saved.ruleDetails;
  /** A saved token is encrypted and never shown. It is kept until the user types a new one. */
  const encrypted = isEncrypted(saved) ? saved : '';
  /** "Show" is for the token that is being typed. The next one is hidden again. */
  const isKept = isEncrypted(apiKey);
  useEffect(() => {
    if (isKept) {
      setShown(false);
    }
  }, [isKept]);
  const isCopied = Boolean(tokenSource && apiKey) && apiKey === saved;
  const helpId = (form.saved.id ? !apiKey : !isCopied) ? 'telegram-token-help' : '';
  return (
    <TextField
      id="telegram-token"
      label="Bot token"
      value={isKept ? '' : apiKey}
      mistake={form.mistakes.apiKey}
      helpId={helpId}
      input={{
        type: isShown ? 'text' : 'password',
        autoComplete: 'new-password',
        placeholder: encrypted && 'Saved; type to replace',
      }}
      onChange={(value) => form.changeDetails({ apiKey: value || encrypted })}
    >
      {!isKept && (
        <button type="button" className={shared.link} onClick={() => setShown(!isShown)}>
          {isShown ? 'Hide' : 'Show'}
        </button>
      )}
      {isCopied && <p className={common.note}>Taken from the rule “{tokenSource}”</p>}
      {helpId && (
        <Help
          id={helpId}
          text="BotFather in Telegram gives it."
          part="create-bot"
          link="How to create a bot"
        />
      )}
    </TextField>
  );
};

interface AddressFieldsProps extends TokenFieldProps {
  form: TokenFieldProps['form'] & Pick<RuleForm, 'rule' | 'change'>;
}

/** The name, the chat and the bot token. */
export const AddressFields = ({ lib, form, tokenSource }: AddressFieldsProps) => {
  const chatHelpId = !form.saved.id || !form.details.chatId ? 'telegram-chat-help' : '';
  return (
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
          helpId={chatHelpId}
          onChange={(chatId) => form.changeDetails({ chatId })}
        >
          {chatHelpId && (
            <Help
              id={chatHelpId}
              text="A number or @channel. Add the bot to this chat first."
              part="chat-id"
              link="How to find the number"
            />
          )}
        </TextField>
        <TokenField lib={lib} form={form} tokenSource={tokenSource} />
      </div>
    </>
  );
};
