import { findAttributeKeys } from '../../common/api';
import common from '../../common/common.scss';
import { formatOptions, parseOptions } from '../../rules/options';
import { isAutomatic, RuleDefaults } from '../../rules/ruleSettings';
import { Portal } from '../../types';
import { ChipsInput } from '../controls/chipsInput';
import styles from './form.scss';
import { RuleForm } from './useRuleForm';

const NO_VALUES: string[] = [];

interface MoreFieldsProps {
  portal: Portal;
  form: Pick<RuleForm, 'details' | 'drafts' | 'comparedBy' | 'changeDetails' | 'changeDrafts'>;
  /** The defaults of the server that are known so far. */
  defaults: RuleDefaults;
  /** Suggested keys. The field also searches in ReportPortal. */
  attributeKeys: string[];
}

const withPreferred = (keys: string[]) => keys.flatMap((key) => [key, `${key}?`]);

/**
 * The settings that users rarely change: the previous launch to compare with, the waiting times,
 * the dates and the Telegram options.
 */
export const MoreFields = ({ portal, form, defaults, attributeKeys }: MoreFieldsProps) => {
  const { lib } = portal;
  const { useMemo } = lib.React;
  const { details, drafts, comparedBy, changeDetails, changeDrafts } = form;
  const comparedOptions = useMemo(() => withPreferred(attributeKeys), [attributeKeys]);
  const options = useMemo(() => formatOptions(details.telegramOptions), [details.telegramOptions]);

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
          changeDetails({ [name]: target.value ? Math.max(0, Number(target.value)) : undefined })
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
          changeDetails({ [name]: target.value.trim() ? target.value : undefined })
        }
      />
      <span className={styles.key}>{hint}</span>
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
          draft={drafts.comparedBy}
          options={comparedOptions}
          search={(typed) =>
            findAttributeKeys(portal, typed.replace(/\?$/, '')).then(withPreferred)
          }
          isDisabled={!comparedBy}
          placeholder={
            comparedBy?.length === 0
              ? 'Name alone; add an attribute, with ? at the end it is preferred'
              : 'Add an attribute; with ? at the end it is preferred, not required'
          }
          onDraft={(draft) => changeDrafts({ comparedBy: draft })}
          onChange={(keys) => changeDetails({ comparedBy: keys })}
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
          draft={drafts.option}
          options={NO_VALUES}
          placeholder="disable_notification:true, message_thread_id:12 or any field of sendMessage"
          onDraft={(draft) => changeDrafts({ option: draft })}
          onChange={(texts) => changeDetails({ telegramOptions: parseOptions(texts) })}
        />
      </div>
    </details>
  );
};
