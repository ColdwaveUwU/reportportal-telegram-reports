import { act, renderHook } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';

import * as rule from '../src/components/rules/rule';
import { Mistakes } from '../src/components/rules/rule';
import { Rule } from '../src/components/rules/types';
import { useRuleForm } from '../src/components/settings/form/useRuleForm';
import { createReportPortal, makeRule } from './reportPortal';

const KNOWN = { isPending: false, problem: '', text: '' };

const draw = (first = makeRule(), condition = KNOWN) => {
  const { lib } = createReportPortal().props;
  const onSave = vi.fn<(rule: Rule) => Promise<void>>(async () => {});
  const onClose = vi.fn();
  const { result, rerender } = renderHook(
    (saved: Rule) =>
      useRuleForm(lib, {
        saved,
        names: [],
        comparedByDefault: ['platform'],
        getCondition: () => condition,
        onSave,
        onClose,
      }),
    { initialProps: first }
  );
  return {
    get: () => result.current,
    save: () => act(async () => result.current.save()),
    replace: rerender,
    onSave,
    onClose,
  };
};

describe('the form of a rule', () => {
  it('is only closed when there is nothing to save', async () => {
    const { save, onSave, onClose } = draw();
    await save();
    expect(onClose).toHaveBeenCalledTimes(1);
    expect(onSave).not.toHaveBeenCalled();
  });

  it('tells no mistakes before the first attempt to save', async () => {
    const { get, save, onSave } = draw(makeRule({ details: { chatId: '' } }));
    expect(get().mistakes).toEqual({});
    await save();
    expect(Object.keys(get().mistakes)).toEqual(['chatId']);
    expect(onSave).not.toHaveBeenCalled();
  });

  it('waits for the check of a condition only where that is of use', () => {
    const pending = { ...KNOWN, isPending: true };
    expect(draw(makeRule(), pending).get().canSave).toBe(false);
    const byHand = makeRule({ details: { automatic: undefined } });
    expect(draw(byHand, pending).get().canSave).toBe(true);
    expect(draw().get().canSave).toBe(true);
  });

  /** The Notifications page of ReportPortal can change sendCase of a rule with a condition. */
  it('saves "always" beside a condition, and the default comparison of the server', async () => {
    const saved = makeRule({
      sendCase: 'failed',
      details: { condition: '1 > 0', comparedBy: undefined },
    });
    const { get, save, onSave } = draw(saved);
    act(() => get().change({ ruleName: ' Other ' }));
    await save();
    expect(onSave.mock.calls).toMatchObject([
      [{ ruleName: 'Other', sendCase: 'always', ruleDetails: { comparedBy: ['platform'] } }],
    ]);
  });

  it('sends by the saved rule only what that would send', () => {
    const { get } = draw();
    expect(get().getSenderId('messageTemplate')).toBe('1');
    act(() => get().changeDetails({ messageTemplate: 'Other' }));
    expect(get().getSenderId('messageTemplate')).toBe('1');
    act(() => get().changeDetails({ messageTemplate: ' ' }));
    expect(get().getSenderId('messageTemplate')).toBe('');
    act(() => get().changeDetails({ messageTemplate: 'Hello', chatId: '-1002' }));
    expect(get().getSenderId('messageTemplate')).toBe('');
    const { id, ...unsaved } = makeRule();
    expect(draw(unsaved).get().getSenderId('messageTemplate')).toBe('');
  });

  it('takes the token of a colleague every time, until another one is typed', () => {
    const { get, replace } = draw(makeRule({ details: { apiKey: 'enc:1' } }));
    replace(makeRule({ enabled: false, details: { apiKey: 'enc:2' } }));
    expect(get().rule.enabled).toBe(false);
    replace(makeRule({ details: { apiKey: 'enc:3' } }));
    expect(get().details.apiKey).toBe('enc:3');
    act(() => get().changeDetails({ apiKey: '1:typed' }));
    replace(makeRule({ details: { apiKey: 'enc:4' } }));
    expect(get().details.apiKey).toBe('1:typed');
  });

  it('forgets why it was refused when it is saved again, and sends no spaces around', async () => {
    const { get, save, onSave } = draw();
    onSave.mockRejectedValueOnce(new Error('Refused'));
    act(() => get().changeDetails({ chatId: ' -1002 ', apiKey: ' 1:new\n' }));
    await save();
    expect(get()).toMatchObject({ error: 'Refused', busy: false });
    onSave.mockReturnValueOnce(new Promise(() => {}));
    await save();
    expect(get()).toMatchObject({ error: '', busy: true });
    expect(onSave.mock.calls[1][0].ruleDetails).toMatchObject({ chatId: '-1002', apiKey: '1:new' });
  });

  it('is not saved with a mistake that has no field of its own', async () => {
    const { get, save, onSave } = draw();
    act(() => get().change({ ruleName: 'Other' }));
    const unknown = { other: 'Something is wrong' } as Mistakes;
    const find = vi.spyOn(rule, 'findMistakes').mockReturnValue(unknown);
    await save();
    expect(onSave).not.toHaveBeenCalled();
    find.mockRestore();
    await save();
    expect(onSave).toHaveBeenCalledTimes(1);
  });
});
