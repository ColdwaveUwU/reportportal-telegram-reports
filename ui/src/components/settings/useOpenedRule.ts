import { fetchLaunchNames, fetchRules, hideSecrets, writeRule } from '../common/api';
import {
  copyRule,
  createRule,
  findRule,
  findTokenSource,
  findTwin,
  isSameRule,
} from '../rules/rule';
import { Rule } from '../rules/types';
import { Portal } from '../types';
import { Run } from './useAction';
import { ADD_ID, getPartId } from './useNextFocus';
import { Refusal, RuleList } from './useRules';

/** The rule that is open in the form. */
interface Opened {
  rule: Rule;
  /**
   * The same rule as ReportPortal stores it, with the encrypted chat. It is null for a new rule.
   */
  kept: Rule | null;
  /** The name of the rule that the bot token was copied from. */
  tokenSource: string;
  /** The id of the button that opened the form. It gets the focus back. */
  opener: string;
  /** Whether the rule has just been created in this form. */
  isCreated: boolean;
}

/** Opens a rule in the form and saves it. */
export const useOpenedRule = (
  portal: Portal,
  { rules, read, reload, withChats, runOnRule }: RuleList,
  run: Run,
  focusNext: (id: string) => void
) => {
  const { useEffect, useState } = portal.lib.React;
  const [opened, setOpened] = useState<Opened | null>(null);
  /** Suggestions for the "Launches" field. */
  const [launchNames, setLaunchNames] = useState<string[]>([]);

  useEffect(() => {
    fetchLaunchNames(portal)
      .then(setLaunchNames)
      .catch(() => setLaunchNames([]));
    // eslint-disable-next-line react-hooks/exhaustive-deps -- runs once: another project resets the component
  }, []);

  const open = (
    opener: string,
    choose: (shown: Rule[], kept: Rule[]) => Omit<Opened, 'opener' | 'isCreated'>
  ) => {
    focusNext(opener);
    run(async () => {
      const { shown, kept } = await read();
      setOpened({ ...choose(shown, kept), opener, isCreated: false });
    });
  };

  const add = () =>
    open(ADD_ID, (shown) => {
      const source = findTokenSource(shown);
      return { rule: createRule(source), kept: null, tokenSource: source?.ruleName || '' };
    });

  const edit = (id: number | undefined) =>
    open(getPartId('edit', id), (shown, kept) => ({
      rule: findRule(shown, id),
      kept: findRule(kept, id),
      tokenSource: '',
    }));

  const copy = (id: number | undefined) =>
    open(getPartId('copy', id), (shown) => {
      const source = findRule(shown, id);
      const names = shown.map(({ ruleName }) => ruleName);
      return { rule: copyRule(source, names), kept: null, tokenSource: source.ruleName };
    });

  const close = (next = opened?.opener || '') => {
    focusNext(next);
    setOpened(null);
  };

  /**
   * Does not allow a second rule that does the same. If the rule already had such a twin when it
   * was opened, it can still be saved.
   */
  const refuseTwin = (rule: Rule) => {
    const twin = findTwin(rules || [], rule);
    if (twin && !(rule.id && findTwin([twin], opened?.rule || rule))) {
      throw new Refusal(
        `The rule “${twin.ruleName}” sends the same to this chat already: change the chat, the launches or the message`
      );
    }
  };

  /**
   * Stops the first attempt to save if a colleague has changed the rule meanwhile. The next attempt
   * overwrites their changes.
   */
  const refuseChanged = async (id: number | undefined) => {
    if (!opened?.kept) {
      return;
    }
    const kept = findRule(await fetchRules(portal), id);
    /**
     * The encrypted chat changes with every save. So if the stored rules differ, the real chats are
     * compared.
     */
    const [rule] = isSameRule(kept, opened.kept) ? [opened.rule] : await withChats([kept]);
    if (!isSameRule(rule, opened.rule)) {
      setOpened({ ...opened, rule, kept });
      throw new Refusal(
        'The rule has changed since you opened it. Save again to put yours in its place, or discard your changes and open the new one'
      );
    }
  };

  /**
   * Opens a new rule again after it is created, so that the user can check it by sending a message.
   * The form needs the stored rule: with its id, the next save changes this rule and does not create
   * another one. Returns false if the rule could not be loaded.
   */
  const reopen = async (id: number | undefined) => {
    try {
      const { shown, kept } = await read();
      const opener = getPartId('edit', id);
      const found = { rule: findRule(shown, id), kept: findRule(kept, id) };
      setOpened({ ...found, tokenSource: '', opener, isCreated: true });
      return true;
    } catch {
      return false;
    }
  };

  const write = async (rule: Rule) => {
    refuseTwin(rule);
    const encrypted = await hideSecrets(portal, rule);
    /**
     * This check is the last step before saving, to leave as little time as possible for other
     * changes.
     */
    await refuseChanged(rule.id);
    const id = await writeRule(portal, encrypted);
    if (!rule.id && (await reopen(id))) {
      return;
    }
    close(getPartId('edit', id));
    run(() => reload('The rule is saved'));
  };

  const save = (rule: Rule) => (rule.id ? runOnRule(rule.id, () => write(rule)) : write(rule));

  /** The names that other rules already have. */
  const otherNames = (rules || [])
    .filter(({ id }) => id !== opened?.rule.id)
    .map(({ ruleName }) => ruleName);

  return { opened, launchNames, otherNames, add, edit, copy, close, save };
};
