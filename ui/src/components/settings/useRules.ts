import { changeRule, checkCondition, fetchRules, showChats } from '../common/api';
import { findRule, switchAutomatic } from '../rules/rule';
import { Rule } from '../rules/types';
import { Portal } from '../types';
import { describeError } from '../utils';
import { Run } from './useAction';

/** An error found by the page, not by the server. The rules need no reload after it. */
export class Refusal extends Error {}

interface RulesOptions {
  canEdit: boolean;
  run: Run;
  /** Called when a rule disappears from the list because somebody else deleted it. */
  onGone: () => void;
}

/** Loads the rules of the project and changes their switches. */
export const useRules = (portal: Portal, { canEdit, run, onGone }: RulesOptions) => {
  const { useEffect, useState } = portal.lib.React;
  const [rules, setRules] = useState<Rule[] | null>(null);
  /** Whether the first load failed. The page then offers "Try again" until a load succeeds. */
  const [isFailed, setFailed] = useState(false);

  /**
   * Decrypts the chats if the user may edit rules. Other users do not see chats, and the server
   * would refuse.
   */
  const withChats = async (found: Rule[]) => (canEdit ? showChats(portal, found) : found);

  /** Shows the rules at once, and the chats when they arrive. */
  const draw = async (found: Rule[]) => {
    setRules(found);
    setRules(await withChats(found));
  };
  const load = () => fetchRules(portal).then(draw);

  const start = () =>
    run(() =>
      load().catch((reason) => {
        setFailed(true);
        throw reason;
      })
    );
  // eslint-disable-next-line react-hooks/exhaustive-deps -- runs once: another project resets the component
  useEffect(start, []);

  /**
   * Reloads the list after a finished action. If the reload fails, the message says that the action
   * itself has succeeded.
   */
  const reload = (done: string) =>
    fetchRules(portal)
      .catch((reason) => {
        throw new Error(`${done}, but the list below is not up to date: ${describeError(reason)}`);
      })
      .then(draw);

  /**
   * Loads the rules again, because a colleague may have edited them. Returns them twice: with real
   * chats and as they are stored.
   */
  const read = async () => {
    const kept = await fetchRules(portal);
    const shown = await withChats(kept);
    setRules(shown);
    return { shown, kept };
  };

  const dropGone = async (id: number | undefined) => {
    const found = await fetchRules(portal);
    if (!found.some((rule) => rule.id === id)) {
      onGone();
      setRules((shown) => shown && shown.filter((rule) => rule.id !== id));
    }
  };

  /**
   * Runs an action on a rule. The action may fail because somebody has deleted the rule. The error
   * is shown at once. Then the list is checked, and the deleted rule is removed from it.
   */
  const runOnRule = async (id: number | undefined, action: () => Promise<unknown>) => {
    try {
      await action();
    } catch (reason) {
      if (!(reason instanceof Refusal)) {
        dropGone(id).catch(() => {});
      }
      throw reason;
    }
  };

  /**
   * Shows the change at once, then loads the rules again. ReportPortal may overwrite the change:
   * another request that was already running can save the old rules after it.
   */
  const change = async (id: number | undefined, changed: (rule: Rule) => Rule) => {
    setRules(await changeRule(portal, id, changed));
    await load();
  };

  /**
   * Does not turn on Auto-report for a rule with a broken condition. The server would send its
   * message after every launch.
   */
  const checkBeforeReport = async (id: number | undefined) => {
    const { condition } = findRule(await fetchRules(portal), id).ruleDetails;
    const problem = condition && (await checkCondition(portal, condition));
    if (problem) {
      throw new Refusal(
        `Auto-report is not switched on, the condition is not understood: ${problem}. Edit the rule to switch it on there and correct the condition`
      );
    }
  };

  const switchRule = (id: number | undefined, isOn: boolean) =>
    run(() => runOnRule(id, () => change(id, (rule) => ({ ...rule, enabled: isOn }))));

  const switchReport = (id: number | undefined, isOn: boolean) =>
    run(() =>
      runOnRule(id, async () => {
        if (isOn) {
          await checkBeforeReport(id);
        }
        await change(id, (rule) => switchAutomatic(rule, isOn));
      })
    );

  return {
    rules,
    isFailed,
    start,
    read,
    reload,
    withChats,
    runOnRule,
    switchRule,
    switchReport,
  };
};

export type RuleList = ReturnType<typeof useRules>;
