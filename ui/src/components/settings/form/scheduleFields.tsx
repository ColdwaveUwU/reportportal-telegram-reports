import common from '../../common/common.scss';
import { isAutomatic } from '../../rules/ruleSettings';
import { CONDITIONS, SEND_CASES } from '../../rules/sendCase';
import { Portal } from '../../types';
import { getMistakeId } from '../../utils';
import controls from '../controls/controls.scss';
import { KeyedText } from '../controls/keyedText';
import { TextKeys } from '../controls/useKeyList';
import shared from '../shared.scss';
import { useSendCases } from '../useSendCases';
import styles from './form.scss';
import { RuleForm } from './useRuleForm';

const OWN_CONDITION = 'condition';

interface ConditionFieldProps {
  lib: Portal['lib'];
  form: Pick<RuleForm, 'details' | 'condition' | 'changeDetails'>;
  keys: TextKeys;
}

interface ScheduleFieldsProps extends ConditionFieldProps {
  form: ConditionFieldProps['form'] & Pick<RuleForm, 'saved' | 'rule' | 'change'>;
  /** Whether the project switch of Telegram is on. */
  isTelegramOn: boolean;
}

const describeAutoReport = (
  { rule, details }: Pick<RuleForm, 'rule' | 'details'>,
  isTelegramOn: boolean
) => {
  if (!isAutomatic(details)) {
    return 'The message is sent only by hand. Switch this on to send it after launches too.';
  }
  if (!isTelegramOn) {
    return 'Nothing is sent by itself now: “Send messages about launches to Telegram” above the list of rules is off.';
  }
  return rule.enabled
    ? 'The message is sent when a launch is finished and its auto-analysis is over.'
    : 'The rule is off: switch it on in the list of rules, and the message is sent after launches.';
};

const ConditionField = ({ lib, form, keys }: ConditionFieldProps) => {
  const { problem, text } = form.condition;
  return (
    <KeyedText
      lib={lib}
      id="telegram-condition"
      label="Condition"
      text={form.details.condition || ''}
      placeholder="{passingRate} < 95 or {newFailures} > 0"
      className={styles.condition}
      keys={keys}
      mistake={problem}
      onChange={(condition) => form.changeDetails({ condition })}
    >
      <p
        id={getMistakeId('telegram-condition', problem)}
        className={`${controls.hint} ${problem ? common.problem : ''}`}
      >
        {text}
      </p>
      <p className={controls.hint}>
        Type <code>{'{'}</code> to find a value. <code>10%</code> beside a number of tests is a part
        of all of them. In <code>{'{attributes.branch} = release/*'}</code> the star is any text.{' '}
        <code>and</code>, <code>or</code>, <code>not</code>, <code>+ - * /</code> and brackets work
        too.
      </p>
    </KeyedText>
  );
};

/** Auto-report and its condition. */
export const ScheduleFields = ({ lib, form, keys, isTelegramOn }: ScheduleFieldsProps) => {
  const describeCase = useSendCases(lib);
  const { rule, details, saved } = form;
  const isReporting = isAutomatic(details);
  const hasCondition = details.condition !== undefined;
  /** If the rule has a choice that this page does not know, it stays in the list. */
  const sendCases = Array.from(new Set([...Object.keys(SEND_CASES), saved.sendCase]));

  /** Every rule must have a choice of ReportPortal. A rule with an own condition has "always". */
  const changeCase = (sendCase: string) => {
    const isOwn = sendCase === OWN_CONDITION;
    form.changeDetails({ condition: isOwn ? CONDITIONS[rule.sendCase] || '' : undefined });
    form.change({ sendCase: isOwn ? 'always' : sendCase });
  };

  return (
    <>
      <div className={common.field}>
        <label className={shared.switch} htmlFor="telegram-automatic">
          <input
            id="telegram-automatic"
            type="checkbox"
            checked={isReporting}
            onChange={({ target }) =>
              form.changeDetails({ automatic: target.checked || undefined })
            }
          />
          <span className={common.label}>Auto-report</span>
        </label>
        <p className={common.note}>{describeAutoReport(form, isTelegramOn)}</p>
      </div>
      {isReporting && (
        <label className={common.field} htmlFor="telegram-case">
          <span className={common.label}>When to send</span>
          <select
            id="telegram-case"
            className={common.input}
            value={hasCondition ? OWN_CONDITION : rule.sendCase}
            onChange={({ target }) => changeCase(target.value)}
          >
            {sendCases.map((value) => (
              <option key={value} value={value}>
                {describeCase(value)}
              </option>
            ))}
            <option value={OWN_CONDITION}>By a condition of my own</option>
          </select>
        </label>
      )}
      {isReporting && hasCondition && <ConditionField lib={lib} form={form} keys={keys} />}
    </>
  );
};
