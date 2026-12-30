import { describe, expect, it } from 'vitest';

import {
  areTwins,
  getPreviewed,
  RuleDetails,
  tidyDetails,
} from '../src/components/rules/ruleSettings';

const FULL: Required<RuleDetails> = {
  chatId: '-1001',
  apiKey: 'enc:token',
  messageTemplate: 'Hello',
  passedTemplate: 'Fine',
  automatic: true,
  triage: true,
  triageText: '/check',
  triageReply: 'Done',
  condition: '1 > 0',
  comparedBy: ['platform'],
  timeZone: 'UTC',
  language: 'en',
  failureLine: '{name}',
  telegramOptions: { protect_content: true },
};
const NAMES = Object.keys(FULL) as (keyof RuleDetails)[];

const without = (name: string) =>
  Object.fromEntries(Object.entries(FULL).filter(([other]) => other !== name));

/**
 * Each test lists the settings that are left out. A new setting is expected everywhere until it is
 * added to a list.
 */
describe('the settings of a rule', () => {
  it('go to the preview of the message but for the address, the switch and the reply', () => {
    const left = NAMES.filter((name) => !(name in getPreviewed(FULL, false)));
    expect(left.sort()).toEqual([
      'apiKey',
      'automatic',
      'chatId',
      'telegramOptions',
      'triageReply',
    ]);
  });

  it('go to the preview of the reply but for what only the message has', () => {
    const left = NAMES.filter((name) => !(name in getPreviewed(FULL, true)));
    expect(left.sort()).toEqual([
      'apiKey',
      'automatic',
      'chatId',
      'condition',
      'messageTemplate',
      'passedTemplate',
      'telegramOptions',
      'triageText',
    ]);
  });

  it('tell twins apart but for the token, the switch and a comparison one of them leaves out', () => {
    const left = NAMES.filter((name) => areTwins(without(name), FULL));
    expect(left.sort()).toEqual(['apiKey', 'automatic', 'comparedBy']);
    expect(areTwins({ ...FULL, comparedBy: [] }, FULL)).toBe(false);
    expect(areTwins({ comparedBy: undefined }, { comparedBy: ['a'] })).toBe(true);
    expect(areTwins({ ...FULL, apiKey: 'enc:other' }, FULL)).toBe(true);
  });

  it('tell nothing of twins when they are empty in one and absent in the other', () => {
    const empty = { ...FULL, timeZone: '', messageTemplate: '' };
    const { timeZone, messageTemplate, ...absent } = FULL;
    expect(areTwins(empty, absent)).toBe(true);
    expect(areTwins(empty, FULL)).toBe(false);
    const blank = tidyDetails({ passedTemplate: ' ' });
    expect(areTwins(blank, tidyDetails({}))).toBe(true);
  });

  it('of a triage are of no use while that is off', () => {
    const off = without('triage');
    const changed = { ...off, triageText: 'Another', triageReply: 'Another' };
    expect(areTwins(changed, off)).toBe(true);
  });

  it('that the page does not know are kept and may change anything', () => {
    const later = { chatId: '-1001', later: { a: 1 } } as RuleDetails;
    expect(tidyDetails(later)).toEqual(later);
    expect(getPreviewed(later, false)).toEqual({ later: { a: 1 } });
    expect(getPreviewed(later, true)).toEqual({ later: { a: 1 } });
    expect(areTwins(later, { chatId: '-1001' })).toBe(false);
  });

  it('of the former versions are left out', () => {
    const old = { chatId: '1', analysisQuietMinutes: 5, analysisLimitMinutes: 1 } as RuleDetails;
    expect(tidyDetails(old)).toEqual({ chatId: '1' });
  });

  it('are not mixed up with what every object has', () => {
    const odd = { chatId: '1', constructor: 'a', toString: 'b' } as unknown as RuleDetails;
    expect(tidyDetails(odd)).toEqual(odd);
    expect(getPreviewed(odd, false)).toEqual({ constructor: 'a', toString: 'b' });
  });

  it('are left to the server when they are of no use, and there is always a chat', () => {
    const useless = {
      telegramOptions: ['silent'],
      condition: ' ',
      comparedBy: { a: 1 },
      timeZone: null,
    } as unknown as RuleDetails;
    expect(tidyDetails(useless)).toEqual({ chatId: '' });
    expect(tidyDetails(null)).toEqual({ chatId: '' });
    expect(tidyDetails({ chatId: null } as unknown as RuleDetails)).toEqual({ chatId: '' });
    expect(tidyDetails({ chatId: -1001 } as unknown as RuleDetails)).toEqual({ chatId: '-1001' });
  });
});
