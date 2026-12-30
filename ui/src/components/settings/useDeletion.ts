import { removeRule } from '../common/api';
import { Portal } from '../types';
import { Run } from './useAction';
import { getPartId, LIST_ID } from './useNextFocus';
import { RuleList } from './useRules';

/** Deletes a rule after the user confirms it. Only one question is open at a time. */
export const useDeletion = (
  portal: Portal,
  { runOnRule, reload }: RuleList,
  run: Run,
  focusNext: (id: string) => void
) => {
  const { useEffect, useState } = portal.lib.React;
  /** The rule that the open question is about. */
  const [askedId, setAskedId] = useState<number | undefined>();

  const ask = (id: number | undefined) => {
    focusNext(getPartId('question', id));
    setAskedId(id);
  };

  const keep = (id: number | undefined) => {
    focusNext(getPartId('delete', id));
    setAskedId(undefined);
  };

  /** Escape is the same as "Keep". While a rule is open, the form replaces the list with the question. */
  useEffect(() => {
    const onKeyDown = ({ key }: KeyboardEvent) => {
      if (key === 'Escape' && askedId !== undefined && document.getElementById(LIST_ID)) {
        keep(askedId);
      }
    };
    document.addEventListener('keydown', onKeyDown);
    return () => document.removeEventListener('keydown', onKeyDown);
  });

  const remove = (id: number) => {
    focusNext(getPartId('question', id));
    run(async () => {
      await runOnRule(id, () => removeRule(portal, id));
      setAskedId(undefined);
      await reload('The rule is deleted');
    });
  };

  return { askedId, ask, keep, remove };
};
