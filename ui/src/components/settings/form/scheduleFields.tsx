import common from '../../common/common.scss';
import { isAutomatic } from '../../rules/ruleSettings';
import { FAILED_TESTS, findCondition, SEND_CASES } from '../../rules/sendCase';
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
const FAILED = 'failedTests';
const VERDICT = 'telegram-case-verdict';

interface ConditionFieldProps {
  lib: Portal['lib'];
  form: Pick<RuleForm, 'details' | 'condition' | 'changeDetails'>;
  keys: TextKeys;
  /** Tells whether the launch of the preview meets the condition or the choice. */
  verdict: string;
}

interface ScheduleFieldsProps extends ConditionFieldProps {
  form: ConditionFieldProps['form'] & Pick<RuleForm, 'saved' | 'rule' | 'change'>;
  /** Whether the project switch of Telegram is on. */
  isTelegramOn: boolean;
  /** Whether there is something to tell about a ready choice. */
  isVerdictShown: boolean;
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

const ConditionField = ({ lib, form, keys, verdict }: ConditionFieldProps) => {
  const { problem } = form.condition;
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
        {verdict}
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
export const ScheduleFields = ({
  lib,
  form,
  keys,
  isTelegramOn,
  verdict,
  isVerdictShown,
}: ScheduleFieldsProps) => {
  const { useState } = lib.React;
  const describeCase = useSendCases(lib);
  const { rule, details, saved } = form;
  const isReporting = isAutomatic(details);
  const { condition } = details;
  /**
   * Whether the user writes the condition. The field must stay when the typed text becomes equal to
   * the ready condition.
   */
  const [isWritten, setWritten] = useState(condition !== FAILED_TESTS.condition);
  const isReady = condition === FAILED_TESTS.condition && !isWritten;
  const isOwnShown = condition !== undefined && !isReady;
  const isTold = isVerdictShown && !isOwnShown;
  const chosen = isReady ? FAILED : OWN_CONDITION;
  /** If the rule has a choice that this page does not know, it stays in the list. */
  const [always, ...sendCases] = Array.from(new Set([...Object.keys(SEND_CASES), saved.sendCase]));

  /** Every rule must have a choice of ReportPortal. A rule with an own condition has "always". */
  const changeCase = (sendCase: string) => {
    const isOwn = sendCase === OWN_CONDITION;
    setWritten(isOwn);
    if (sendCase === FAILED) {
      form.changeDetails({ condition: FAILED_TESTS.condition });
    } else {
      form.changeDetails({
        condition: isOwn ? condition ?? (findCondition(rule.sendCase) || '') : undefined,
      });
    }
    form.change({ sendCase: isOwn || sendCase === FAILED ? 'always' : sendCase });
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
        <div className={`${common.field} ${common.appear}`}>
          <label htmlFor="telegram-case">
            <span className={common.label}>When to send</span>
            <select
              id="telegram-case"
              aria-describedby={isTold ? VERDICT : undefined}
              className={common.input}
              value={condition === undefined ? rule.sendCase : chosen}
              onChange={({ target }) => changeCase(target.value)}
            >
              <option value={always}>{describeCase(always)}</option>
              <option value={FAILED}>{FAILED_TESTS.label}</option>
              {sendCases.map((value) => (
                <option key={value} value={value}>
                  {describeCase(value)}
                </option>
              ))}
              <option value={OWN_CONDITION}>By a condition of my own</option>
            </select>
          </label>
          {isTold && (
            <p id={VERDICT} role="status" className={common.note}>
              {verdict}
            </p>
          )}
        </div>
      )}
      {isReporting && isOwnShown && (
        <ConditionField lib={lib} form={form} keys={keys} verdict={verdict} />
      )}
    </>
  );
};
