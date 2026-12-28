import common from '../common/common.scss';
import { ExtensionProps, LaunchValues, RuleDetails } from '../common/types';
import { ChipsInput } from './chipsInput';
import { DEFAULTS, formatOption, parseOption } from './rules';
import styles from './settings.scss';

const ATTRIBUTE = 'attributes.';

interface MoreSettingsProps {
  lib: ExtensionProps['lib'];
  details: RuleDetails;
  /** The values of the launch chosen for the preview: its attributes are offered. */
  values: LaunchValues;
  onChange: (changes: RuleDetails) => void;
}

/** What a rule mostly keeps as it is: the launch to compare with, the wait for the analysis, the options of Telegram. */
export const MoreSettings = ({ lib, details, values, onChange }: MoreSettingsProps) => {
  const { comparedBy = DEFAULTS.comparedBy, telegramOptions = {} } = details;
  const attributes = Object.keys(values)
    .filter((key) => key.startsWith(ATTRIBUTE))
    .map((key) => key.slice(ATTRIBUTE.length));

  const minutes = (
    name: 'analysisQuietMinutes' | 'analysisLimitMinutes',
    label: string,
    step: number
  ) => (
    <label className={common.field} htmlFor={`telegram-${name}`}>
      <span className={common.label}>{label}</span>
      <input
        id={`telegram-${name}`}
        className={common.input}
        type="number"
        min={0}
        step={step}
        defaultValue={details[name]}
        placeholder={String(DEFAULTS[name])}
        onChange={({ target }) =>
          onChange({ [name]: target.value ? Math.max(0, Number(target.value)) : undefined })
        }
      />
    </label>
  );

  return (
    <details className={styles.more}>
      <summary>More settings</summary>
      <div className={common.field}>
        <ChipsInput
          lib={lib}
          id="telegram-compared"
          label="Compare with the previous launch of the same"
          values={comparedBy}
          options={attributes.flatMap((key) => [key, `${key}?`])}
          placeholder="Add an attribute; with ? at the end it is preferred, not required"
          onChange={(keys) => onChange({ comparedBy: keys })}
        />
      </div>
      <div className={styles.pair}>
        {minutes('analysisQuietMinutes', 'Send when auto-analysis is quiet for, minutes', 0.5)}
        {minutes('analysisLimitMinutes', 'Wait for it at most, minutes', 1)}
      </div>
      <div className={common.field}>
        <ChipsInput
          lib={lib}
          id="telegram-options"
          label="Options of Telegram"
          values={Object.entries(telegramOptions).map(formatOption)}
          options={[]}
          placeholder="disable_notification:true, message_thread_id:12 or any field of sendMessage"
          onChange={(texts) =>
            onChange({ telegramOptions: Object.fromEntries(texts.map(parseOption)) })
          }
        />
      </div>
    </details>
  );
};
