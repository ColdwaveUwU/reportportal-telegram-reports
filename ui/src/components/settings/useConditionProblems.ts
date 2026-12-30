import { checkCondition } from '../common/api';
import { Rule } from '../rules/types';
import { Portal } from '../types';

/**
 * Checks the conditions of the rules. The returned function gives the warning for a rule, or an
 * empty string.
 */
export const useConditionProblems = (portal: Portal, rules: Rule[] | null) => {
  const { useEffect, useRef, useState } = portal.lib.React;
  /** The problems by condition. A condition can be any text, even a name that every object has. */
  const [problems, setProblems] = useState(new Map<string, string>());
  const asked = useRef(new Set<string>());

  /**
   * Checks each condition once. If a check fails, it is repeated the next time the rules are
   * loaded.
   */
  useEffect(() => {
    rules?.forEach(({ ruleDetails: { condition } }) => {
      if (condition && !asked.current.has(condition)) {
        asked.current.add(condition);
        checkCondition(portal, condition)
          .then((problem) => setProblems((known) => new Map(known).set(condition, problem)))
          .catch(() => asked.current.delete(condition));
      }
    });
    // eslint-disable-next-line react-hooks/exhaustive-deps -- "portal" is a new object on every render, but its content stays the same
  }, [rules]);

  return ({ ruleDetails: { condition = '' } }: Rule) => {
    const problem = problems.get(condition);
    return problem ? `The condition is not understood, so the rule sends always: ${problem}` : '';
  };
};
