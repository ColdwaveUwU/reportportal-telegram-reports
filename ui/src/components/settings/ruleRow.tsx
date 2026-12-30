import common from '../common/common.scss';
import { describeRule, findMistakes } from '../rules/rule';
import { isAutomatic } from '../rules/ruleSettings';
import { Rule } from '../rules/types';
import styles from './settings.scss';
import shared from './shared.scss';
import { getPartId } from './useNextFocus';

type RuleAction = (id: number | undefined) => void;
type RuleSwitch = (id: number | undefined, isOn: boolean) => void;

interface RuleActions {
  switchRule: RuleSwitch;
  switchReport: RuleSwitch;
  edit: RuleAction;
  copy: RuleAction;
  askToDelete: RuleAction;
  keep: RuleAction;
  remove: (id: number) => void;
}

interface RuleButtonsProps {
  id: number | undefined;
  busy: boolean;
  actions: RuleActions;
}

const RuleButtons = ({ id, busy, actions }: RuleButtonsProps) => {
  const button = (part: 'edit' | 'copy' | 'delete', text: string, action: RuleAction) => (
    <button
      id={getPartId(part, id)}
      type="button"
      className={shared.link}
      disabled={busy}
      onClick={() => action(id)}
    >
      {text}
    </button>
  );
  return (
    <>
      {button('edit', 'Edit', actions.edit)}
      {button('copy', 'Copy', actions.copy)}
      {button('delete', 'Delete', actions.askToDelete)}
    </>
  );
};

/**
 * This must be a separate component. Otherwise React would reuse the pressed "Delete" button as
 * "Keep", and the focus would stay on it.
 */
const DeletionQuestion = ({ id, busy, actions }: RuleButtonsProps) => (
  <>
    <span id={getPartId('question', id)} tabIndex={-1}>
      Delete the rule?
    </span>
    <button
      type="button"
      className={`${shared.link} ${shared.danger}`}
      disabled={busy}
      onClick={() => actions.remove(id as number)}
    >
      Delete
    </button>
    <button type="button" className={shared.link} onClick={() => actions.keep(id)}>
      Keep
    </button>
  </>
);

interface RuleRowProps extends Omit<RuleButtonsProps, 'id'> {
  rule: Rule;
  canEdit: boolean;
  /** Whether to show the question about the deletion instead of the buttons. */
  isAsked: boolean;
  /** Empty if the condition is understood. */
  conditionProblem: string;
  describeCase: (sendCase: string) => string;
}

export const RuleRow = ({
  rule,
  canEdit,
  busy,
  isAsked,
  conditionProblem,
  describeCase,
  actions,
}: RuleRowProps) => {
  const { id, ruleName, enabled } = rule;
  const Buttons = isAsked ? DeletionQuestion : RuleButtons;
  return (
    <div className={styles.rule}>
      <label className={shared.switch} htmlFor={`telegram-active-${id}`}>
        <input
          id={`telegram-active-${id}`}
          type="checkbox"
          aria-label={`Rule ${ruleName} is active`}
          checked={enabled}
          disabled={!canEdit}
          aria-disabled={busy}
          onChange={({ target: { checked } }) => !busy && actions.switchRule(id, checked)}
        />
        <span>Active</span>
      </label>
      <div className={styles.about}>
        <div className={common.label}>{ruleName}</div>
        <div>{describeRule(rule, describeCase)}</div>
        {Object.values(findMistakes(rule, conditionProblem)).map((mistake) => (
          <div key={mistake} className={common.problem}>
            {mistake}
          </div>
        ))}
      </div>
      <label className={shared.switch} htmlFor={`telegram-automatic-${id}`}>
        <input
          id={`telegram-automatic-${id}`}
          type="checkbox"
          aria-label={`Auto-report of the rule ${ruleName}`}
          checked={isAutomatic(rule.ruleDetails)}
          disabled={!canEdit || !enabled}
          aria-disabled={busy}
          onChange={({ target: { checked } }) => !busy && actions.switchReport(id, checked)}
        />
        <span>Auto-report</span>
      </label>
      {canEdit && <Buttons id={id} busy={busy} actions={actions} />}
    </div>
  );
};
