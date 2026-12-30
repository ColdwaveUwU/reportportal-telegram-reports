import common from '../../common/common.scss';
import { describeRule } from '../../rules/rule';
import { Portal } from '../../types';
import shared from '../shared.scss';
import { useSendCases } from '../useSendCases';
import styles from './form.scss';
import { keepInPlace } from './keepInPlace';
import { FIELD_IDS, RuleForm } from './useRuleForm';

interface RuleSummaryProps {
  lib: Portal['lib'];
  form: Pick<RuleForm, 'whole' | 'mistakes'>;
}

/**
 * Stands before the "Save" button. Names the required fields that are still empty. When all of them
 * are filled in without mistakes, tells in one line what the rule does.
 */
export const RuleSummary = ({ lib, form: { whole, mistakes } }: RuleSummaryProps) => {
  const describeCase = useSendCases(lib);
  const { chatId = '', apiKey = '' } = whole.ruleDetails;
  const empty = [
    { label: 'Name', id: FIELD_IDS.ruleName, text: whole.ruleName },
    { label: 'Chat', id: FIELD_IDS.chatId, text: chatId },
    { label: 'Bot token', id: FIELD_IDS.apiKey, text: apiKey },
  ].filter(({ text }) => !text.trim());

  if (!empty.length) {
    return Object.values(mistakes).some(Boolean) ? (
      <p className={common.field}>Correct the marked fields to save the rule.</p>
    ) : (
      <p className={`${common.field} ${styles.summary}`}>
        To {chatId.trim()}: {describeRule(whole, describeCase)}
      </p>
    );
  }
  return (
    <p className={common.field}>
      Left to fill in:{' '}
      {empty.map(({ label, id }, index) => (
        <span key={id}>
          {index > 0 && ', '}
          <button
            type="button"
            className={shared.link}
            onMouseDown={keepInPlace}
            onClick={() => document.getElementById(id)?.focus()}
          >
            {label}
          </button>
        </span>
      ))}
    </p>
  );
};
