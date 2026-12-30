import common from '../../common/common.scss';
import { TRIAGE_TEXT } from '../../rules/rule';
import { hasTriage } from '../../rules/ruleSettings';
import { Portal } from '../../types';
import controls from '../controls/controls.scss';
import { KeyedText } from '../controls/keyedText';
import { TextKeys } from '../controls/useKeyList';
import shared from '../shared.scss';
import styles from './form.scss';
import { getReplySamples } from './samples';
import { useDefaultText } from './useDefaultText';
import { RuleForm } from './useRuleForm';

interface TriageFieldsProps {
  lib: Portal['lib'];
  form: Pick<RuleForm, 'saved' | 'details' | 'changeDetails'>;
  keys: TextKeys;
  /** The default reply of the server. It is empty until the server has returned it. */
  defaultReply: string;
  /** Whether the server has answered. Before that, the default reply cannot be recognized. */
  isAnswered: boolean;
}

/**
 * The settings of the triage: the text to copy from the message, and the reply when the triage is
 * done.
 */
export const TriageFields = ({ lib, form, keys, defaultReply, isAnswered }: TriageFieldsProps) => {
  const { details, changeDetails } = form;
  const isOn = hasTriage(details);
  const { triageText = '' } = details;
  const reply = useDefaultText(lib, {
    text: details.triageReply,
    saved: form.saved.ruleDetails.triageReply,
    byDefault: defaultReply,
    onChange: (triageReply) => changeDetails({ triageReply }),
  });

  /**
   * Turns the triage on or off. The texts stay in the rule while it is off. The default text is
   * removed, because it appears again when the triage is turned on.
   */
  const toggle = (isSwitchedOn: boolean) =>
    changeDetails(
      isSwitchedOn
        ? { triage: true, triageText: details.triageText ?? TRIAGE_TEXT }
        : { triage: undefined, triageText: triageText === TRIAGE_TEXT ? undefined : triageText }
    );

  return (
    <>
      <div className={common.field}>
        <label className={shared.switch} htmlFor="telegram-triage">
          <input
            id="telegram-triage"
            type="checkbox"
            checked={isOn}
            onChange={({ target }) => toggle(target.checked)}
          />
          <span className={common.label}>Triage</span>
        </label>
        <p className={common.note}>
          {isOn
            ? 'The message ends with a text to copy for the one who reviews the failures. When the review is done, a reply to the message says so.'
            : 'For teams where a person or a bot reviews the failures. The message gets a text to copy, and a reply when the review is done.'}
        </p>
      </div>
      {isOn && (
        <div className={common.appear}>
          <KeyedText
            lib={lib}
            id="telegram-triage-text"
            label="Text to copy"
            text={triageText}
            placeholder="Leave empty for none"
            className={styles.condition}
            keys={keys}
            onChange={(text) => changeDetails({ triageText: text })}
          >
            <p className={controls.hint}>
              A command or a request for the person or the tool that does the triage. In Telegram a
              tap on it copies it.
            </p>
          </KeyedText>
          <KeyedText
            lib={lib}
            id="telegram-triage-reply"
            label="Reply when the triage is done"
            text={reply.text}
            samples={getReplySamples(defaultReply)}
            fold={{
              heading: 'Reply when the triage is done',
              title: 'Edit the reply',
              isReady: isAnswered,
            }}
            placeholder="Leave empty for the default reply"
            className={styles.reply}
            keys={keys}
            onChange={reply.onChange}
          />
          <p className={controls.hint}>
            When the review is done, open “Send to Telegram” at the launch and press “Send the
            reply”. A bot can use the command <code>sendReply</code>. If the chat has no message
            about the launch, the reply comes as an ordinary message.
          </p>
        </div>
      )}
    </>
  );
};
