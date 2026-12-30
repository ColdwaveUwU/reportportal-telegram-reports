import { RuleDefaults, RuleDetails } from '../../rules/ruleSettings';
import { LaunchValues, Portal, Preview } from '../../types';
import { listAttributes } from '../controls/templateKeys';

/**
 * The result of checking a condition. The preview is null if the request failed. launchId is empty
 * if there was no launch.
 */
interface ConditionCheck {
  condition: string;
  launchId: string;
  preview: Preview | null;
}

/** What the form knows about the condition. */
export interface ConditionState {
  isPending: boolean;
  /** Empty if the condition is understood. */
  problem: string;
}

const describeCondition = (condition: string, check: ConditionCheck | null) => {
  if (!condition.trim()) {
    return 'An empty condition is always met.';
  }
  if (!check) {
    return 'It is being checked...';
  }
  if (!check.preview) {
    return 'It could not be checked.';
  }
  if (check.preview.conditionProblem) {
    return `Not understood: ${check.preview.conditionProblem}`;
  }
  if (!check.launchId) {
    return 'It is understood.';
  }
  return check.preview.isDue
    ? 'The launch in the preview meets this condition.'
    : 'The launch in the preview does not meet this condition.';
};

/**
 * The words of the server. An empty message is no mistake: a template may hide everything when there
 * is nothing to tell.
 */
const EMPTY_MESSAGE = 'the message is empty';

/**
 * Collects what the form needs from the previews. These are the values of the launch, the defaults
 * of the server and the check of the condition. If a preview fails, only the check is lost.
 */
export const usePreviewAnswers = ({ React }: Portal['lib']) => {
  const { useMemo, useState } = React;
  const [values, setValues] = useState<LaunchValues>({});
  const [defaults, setDefaults] = useState<RuleDefaults>({});
  const [texts, setTexts] = useState({ message: '', reply: '' });
  const [check, setCheck] = useState<ConditionCheck | null>(null);
  const [problem, setProblem] = useState('');

  const take = (preview: Preview | null, launchId: string, asked: RuleDetails) => {
    setCheck({ condition: asked.condition || '', launchId, preview });
    setProblem(preview?.problems.find((found) => found !== EMPTY_MESSAGE) || '');
    if (!preview) {
      return;
    }
    setValues(preview.values);
    setTexts({ message: preview.defaultTemplate, reply: preview.defaultReply });
    /**
     * The server returns the settings of the rule and its own defaults together. Only the settings
     * that the rule does not have are defaults.
     */
    const told = Object.entries(preview.settings).filter(
      ([name]) => asked[name as keyof RuleDefaults] === undefined
    );
    setDefaults((known) => ({ ...known, ...Object.fromEntries(told) }));
  };

  const getCondition = (condition = ''): ConditionState => {
    const own = condition.trim() && check?.condition === condition ? check : null;
    return {
      isPending: Boolean(condition.trim()) && !own,
      problem: own?.preview?.conditionProblem || '',
    };
  };

  /**
   * Tells whether the launch meets the condition. An answer about another launch does not count.
   */
  const describe = (condition: string, launchId: string) =>
    describeCondition(
      condition,
      check?.condition === condition && check.launchId === launchId ? check : null
    );

  const attributeKeys = useMemo(() => listAttributes(values), [values]);

  return {
    values,
    attributeKeys,
    defaults,
    defaultTexts: texts,
    /** Whether the first request for a preview has ended, even if it failed. */
    isAnswered: check !== null,
    /** The mistake in the message of the preview. Empty if there is none. */
    problem,
    getCondition,
    describe,
    take,
  };
};
