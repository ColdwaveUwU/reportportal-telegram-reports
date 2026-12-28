import common from '../common/common.scss';
import { KeyedText } from '../common/keyedText';
import { SampleButtons } from '../common/sampleButtons';
import { getReplySamples } from '../common/samples';
import { DefectTypes, ExtensionProps, LaunchValues, RuleDetails } from '../common/types';
import { hasTriage, TRIAGE_TEXT } from './rules';
import styles from './settings.scss';

interface TriageSettingsProps {
  lib: ExtensionProps['lib'];
  details: RuleDetails;
  /** The values of the launch chosen for the preview. */
  values: LaunchValues;
  defectTypes: DefectTypes;
  /** The reply of the server for a rule without its own; empty until it is known. */
  defaultReply: string;
  onChange: (changes: RuleDetails) => void;
}

/** What comes after a message: somebody copies a text from it, looks into the failures, and a reply tells the chat. */
export const TriageSettings = ({
  lib,
  details,
  values,
  defectTypes,
  defaultReply,
  onChange,
}: TriageSettingsProps) => {
  const isOn = hasTriage(details);
  const { triageText = '', triageReply = '' } = details;

  /**
   * The texts stay in the rule while this is off, as the condition does without the Auto-report. One that nobody has changed
   * is not kept: it comes back by itself.
   */
  const toggle = (isSwitchedOn: boolean) =>
    onChange(
      isSwitchedOn
        ? { triage: true, triageText: details.triageText ?? TRIAGE_TEXT }
        : { triage: undefined, triageText: triageText === TRIAGE_TEXT ? undefined : triageText }
    );

  return (
    <>
      <div className={common.field}>
        <label className={styles.switch} htmlFor="telegram-triage">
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
            ? 'The message ends with a text to copy, and a reply to it tells when the triage is done.'
            : 'Switch this on to end the message with a text to copy for the one who looks into the failures, and to reply to it when that is done.'}
        </p>
      </div>
      {isOn && (
        <>
          <KeyedText
            lib={lib}
            id="telegram-triage-text"
            label="Text to copy"
            text={triageText}
            placeholder="Leave empty for none"
            className={styles.condition}
            values={values}
            defectTypes={defectTypes}
            isListed={false}
            onChange={(text) => onChange({ triageText: text })}
          >
            <p className={common.hint}>
              A command or a request for the person or the tool that does the triage. In Telegram a
              tap on it copies it.
            </p>
          </KeyedText>
          <KeyedText
            lib={lib}
            id="telegram-triage-reply"
            label="Reply when the triage is done"
            text={triageReply}
            placeholder="Leave empty for the default reply"
            className={styles.reply}
            values={values}
            defectTypes={defectTypes}
            isListed={false}
            onChange={(text) => onChange({ triageReply: text })}
          >
            <SampleButtons
              lib={lib}
              template={triageReply}
              samples={getReplySamples(defaultReply)}
              onChange={(text) => onChange({ triageReply: text })}
            />
            <p className={common.hint}>
              The tool sends it at the end by the command <code>sendReply</code>. When the chat has
              no message about the launch, it comes as an ordinary one.
            </p>
          </KeyedText>
        </>
      )}
    </>
  );
};
