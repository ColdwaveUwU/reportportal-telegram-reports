import { act, renderHook } from '@testing-library/react';
import { describe, expect, it } from 'vitest';

import { usePreviewAnswers } from '../src/components/settings/form/usePreviewAnswers';
import { Preview } from '../src/components/types';
import { createReportPortal } from './reportPortal';

const PREVIEW: Preview = {
  message: 'Hello',
  length: 5,
  limit: 4096,
  problems: [],
  notes: [],
  isDue: true,
  conditionProblem: '',
  values: { name: 'Web', 'attributes.os': 'linux' },
  defaultTemplate: 'Message',
  defaultReply: 'Reply',
  settings: { timeZone: 'UTC', language: 'en' },
};

const draw = () => {
  const { lib } = createReportPortal().props;
  const { result } = renderHook(() => usePreviewAnswers(lib));
  return {
    get: () => result.current,
    take: (...given: Parameters<ReturnType<typeof usePreviewAnswers>['take']>) =>
      act(() => result.current.take(...given)),
  };
};

describe('the answers of the previews', () => {
  it('tell what is known of the condition', () => {
    const { get, take } = draw();
    const getText = (launchId = '35') => get().describe('1 > 0', launchId);
    expect(get().getCondition(' ')).toEqual({ isPending: false, problem: '' });
    expect(get().describe(' ', '35')).toBe('An empty condition is always met.');
    expect(get().getCondition('1 > 0').isPending).toBe(true);
    expect(getText()).toBe('It is being checked...');
    take(PREVIEW, '35', { condition: '1 > 0' });
    expect(getText()).toBe('A message about the launch in the preview would be sent.');
    /** The user has chosen another launch meanwhile. */
    expect(getText('36')).toBe('It is being checked...');
    take({ ...PREVIEW, isDue: false }, '35', { condition: '1 > 0' });
    expect(getText()).toBe('A message about the launch in the preview would not be sent.');
    take(PREVIEW, '', { condition: '1 > 0' });
    expect(getText('')).toBe('It is understood.');
    take({ ...PREVIEW, conditionProblem: 'no such value' }, '35', { condition: '1 > 0' });
    expect(get().getCondition('1 > 0').problem).toBe('no such value');
    expect(getText()).toBe('Not understood: no such value');
    /** The user has typed another condition meanwhile. */
    expect(get().getCondition('2 > 0').isPending).toBe(true);
  });

  it('let a condition be saved when it could not be checked, and take back nothing else', () => {
    const { get, take } = draw();
    take(PREVIEW, '35', {});
    take(null, '35', { condition: '1 > 0' });
    expect(get().getCondition('1 > 0')).toEqual({ isPending: false, problem: '' });
    expect(get().describe('1 > 0', '35')).toBe('It could not be checked.');
    expect(get().values).toBe(PREVIEW.values);
    expect(get().attributeKeys).toEqual(['os']);
    expect(get().defaultTexts).toEqual({ message: 'Message', reply: 'Reply' });
  });

  it('are defaults only where the rule says nothing', () => {
    const { get, take } = draw();
    take(PREVIEW, '35', { language: 'ru' });
    expect(get().defaults).toEqual({ timeZone: 'UTC' });
    take({ ...PREVIEW, settings: { timeZone: 'CET', language: 'en' } }, '35', { timeZone: 'CET' });
    expect(get().defaults).toEqual({ timeZone: 'UTC', language: 'en' });
  });
});
