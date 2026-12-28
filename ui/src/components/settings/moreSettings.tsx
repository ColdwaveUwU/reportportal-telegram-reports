import { findAttributeKeys } from '../common/api';
import common from '../common/common.scss';
import { ExtensionProps, RuleDefaults, RuleDetails } from '../common/types';
import { ChipsInput } from './chipsInput';
import { formatOption, isAutomatic, parseOption } from './rules';
import styles from './settings.scss';

const NO_VALUES: string[] = [];

interface MoreSettingsProps {
  lib: ExtensionProps['lib'];
  utils: ExtensionProps['utils'];
  project: string;
  details: RuleDetails;
  /** What the server does where the rule says nothing, as far as it has told. */
  defaults: RuleDefaults;
  /** The keys of attributes to offer at once; more are searched for in ReportPortal. */
  attributeKeys: string[];
  onChange: (changes: RuleDetails) => void;
}

const withPreferred = (keys: string[]) => keys.flatMap((key) => [key, `${key}?`]);

/** What a rule mostly keeps as it is: the launch to compare with, the waiting, the dates, the options of Telegram. */
export const MoreSettings = ({
  lib,
  utils,
  project,
  details,
  defaults,
  attributeKeys,
  onChange,
}: MoreSettingsProps) => {
  const { useMemo } = lib.React;
  const { telegramOptions = {} } = details;
  /** A rule saved before the setting appeared has none, and the server tells what it compares by instead. */
  const comparedBy = details.comparedBy || defaults.comparedBy;
  const comparedOptions = useMemo(() => withPreferred(attributeKeys), [attributeKeys]);
  const options = useMemo(
    () => Object.entries(telegramOptions).map(formatOption),
    [details.telegramOptions]
  );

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
        placeholder={String(defaults[name] ?? '')}
        onChange={({ target }) =>
          onChange({ [name]: target.value ? Math.max(0, Number(target.value)) : undefined })
        }
      />
    </label>
  );

  const text = (name: 'timeZone' | 'language' | 'failureLine', label: string, hint: string) => (
    <label className={common.field} htmlFor={`telegram-${name}`}>
      <span className={common.label}>{label}</span>
      <input
        id={`telegram-${name}`}
        className={common.input}
        value={details[name] || ''}
        placeholder={defaults[name]}
        spellCheck={false}
        onChange={({ target }) =>
          onChange({ [name]: target.value.trim() ? target.value : undefined })
        }
      />
      <span className={common.key}>{hint}</span>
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
          values={comparedBy || NO_VALUES}
          options={comparedOptions}
          search={(typed) =>
            findAttributeKeys(utils, project, typed.replace(/\?$/, '')).then(withPreferred)
          }
          isDisabled={!comparedBy}
          placeholder={
            comparedBy?.length === 0
              ? 'Name alone; add an attribute, with ? at the end it is preferred'
              : 'Add an attribute; with ? at the end it is preferred, not required'
          }
          onChange={(keys) => onChange({ comparedBy: keys })}
        />
      </div>
      {isAutomatic(details) && (
        <div className={styles.pair}>
          {minutes('analysisQuietMinutes', 'Send when auto-analysis is quiet for, minutes', 0.5)}
          {minutes('analysisLimitMinutes', 'Wait for it at most, minutes', 1)}
        </div>
      )}
      <div className={styles.pair}>
        {text('timeZone', 'Time zone of dates', 'Such as Europe/Moscow or +03:00')}
        {text('language', 'Language of months and days', 'Such as en or ru')}
      </div>
      {text(
        'failureLine',
        'One line of {newFailures.list}',
        'HTML with {name} and {link} of a test'
      )}
      <div className={common.field}>
        <ChipsInput
          lib={lib}
          id="telegram-options"
          label="Options of Telegram"
          values={options}
          options={NO_VALUES}
          search={null}
          isDisabled={false}
          placeholder="disable_notification:true, message_thread_id:12 or any field of sendMessage"
          onChange={(texts) =>
            onChange({ telegramOptions: Object.fromEntries(texts.map(parseOption)) })
          }
        />
      </div>
    </details>
  );
};
