import common from '../../common/common.scss';
import { describeRule } from '../../rules/rule';
import { Portal } from '../../types';
import shared from '../shared.scss';
import { useSendCases } from '../useSendCases';
import styles from './form.scss';
import { keepInPlace } from './keepInPlace';
import { FIELD_IDS, RuleForm } from './useRuleForm';

interface FieldLinksProps {
  title: string;
  fields: { label: string; id: string }[];
  /** Moves the focus to a field. */
  goTo: (fieldId: string) => void;
}

const FieldLinks = ({ title, fields, goTo }: FieldLinksProps) => (
  <p className={common.field}>
    {title}{' '}
    {fields.map(({ label, id }, index) => (
      <span key={id}>
        {index > 0 && ', '}
        <button
          type="button"
          className={shared.link}
          onMouseDown={keepInPlace}
          onClick={() => goTo(id)}
        >
          {label}
        </button>
      </span>
    ))}
  </p>
);

interface RuleSummaryProps extends Pick<FieldLinksProps, 'goTo'> {
  lib: Portal['lib'];
  form: Pick<RuleForm, 'whole' | 'mistakes' | 'isConditionWrong'>;
  /**
   * The mistake in the message of the preview. Such a rule can be saved, but its message may be
   * refused by Telegram or come with a part that is not filled in.
   */
  messageProblem: string;
}

/**
 * Stands before the "Save" button. Leads to the required fields that are still empty and to the
 * mistakes, on whatever tab they are. When there are none, tells in one line what the rule does.
 */
export const RuleSummary = ({
  lib,
  form: { whole, mistakes, isConditionWrong },
  messageProblem,
  goTo,
}: RuleSummaryProps) => {
  const describeCase = useSendCases(lib);
  const { chatId = '', apiKey = '' } = whole.ruleDetails;
  const required = [
    { label: 'Name', id: FIELD_IDS.ruleName, text: whole.ruleName, mistake: mistakes.ruleName },
    { label: 'Chat', id: FIELD_IDS.chatId, text: chatId, mistake: mistakes.chatId },
    { label: 'Bot token', id: FIELD_IDS.apiKey, text: apiKey, mistake: mistakes.apiKey },
  ];
  const empty = required.filter(({ text }) => !text.trim());
  const wrong = [
    ...required.filter(({ text, mistake }) => text.trim() && mistake),
    ...(isConditionWrong ? [{ label: 'Condition', id: FIELD_IDS.condition }] : []),
    ...(mistakes.attributes ? [{ label: 'Launch attributes', id: FIELD_IDS.attributes }] : []),
  ];

  if (!empty.length && !wrong.length) {
    return messageProblem ? (
      <p className={`${common.field} ${common.problem} ${common.appear}`}>
        The message has a mistake: {messageProblem}
      </p>
    ) : (
      <p className={`${common.field} ${styles.summary}`}>
        To {chatId.trim()}: {describeRule(whole, describeCase)}
      </p>
    );
  }
  return (
    <>
      {empty.length > 0 && <FieldLinks title="Left to fill in:" fields={empty} goTo={goTo} />}
      {wrong.length > 0 && <FieldLinks title="To correct:" fields={wrong} goTo={goTo} />}
    </>
  );
};
