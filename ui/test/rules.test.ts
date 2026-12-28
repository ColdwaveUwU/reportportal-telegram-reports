import { describe, expect, it } from 'vitest';

import {
  CONDITIONS,
  copyRule,
  createRule,
  describeRule,
  findMistakes,
  findTokenSource,
  formatOption,
  getAttributesFilter,
  isLaunchOfRule,
  NAME_LIMIT,
  parseOption,
  SEND_CASES,
} from '../src/components/settings/rules';
import { makeLaunch, makeRule } from './reportPortal';

const LINUX = { key: 'platform', value: 'linux' };
const NIGHTLY = { value: 'nightly' };

describe('isLaunchOfRule', () => {
  const launch = makeLaunch(1, { attributes: [LINUX, { key: 'run', value: 'nightly' }] });

  it('compares the name', () => {
    expect(isLaunchOfRule(makeRule(), launch)).toBe(true);
    expect(isLaunchOfRule(makeRule({ launchNames: ['Web', 'Desktop Tests'] }), launch)).toBe(true);
    expect(isLaunchOfRule(makeRule({ launchNames: ['Web'] }), launch)).toBe(false);
  });

  it('compares all the attributes or any of them; one without a key fits any key', () => {
    const attributes = [LINUX, { key: 'platform', value: 'mac' }];
    expect(isLaunchOfRule(makeRule({ attributes }), launch)).toBe(false);
    expect(isLaunchOfRule(makeRule({ attributes, attributesOperator: 'OR' }), launch)).toBe(true);
    expect(isLaunchOfRule(makeRule({ attributes: [LINUX, NIGHTLY] }), launch)).toBe(true);
    expect(isLaunchOfRule(makeRule({ attributes: [{ key: 'os', value: 'linux' }] }), launch)).toBe(
      false
    );
  });

  it('wants both the name and the attributes', () => {
    const rule = makeRule({ launchNames: ['Web'], attributes: [LINUX], attributesOperator: 'OR' });
    expect(isLaunchOfRule(rule, launch)).toBe(false);
  });
});

describe('getAttributesFilter', () => {
  const COMMA = { key: 'note', value: 'a,b' };

  it('writes the attributes as ReportPortal searches by them', () => {
    expect(getAttributesFilter(makeRule())).toBe('');
    expect(getAttributesFilter(makeRule({ attributes: [LINUX, NIGHTLY] }))).toBe(
      '&filter.has.compositeAttribute=platform%3Alinux%2Cnightly'
    );
    expect(
      getAttributesFilter(makeRule({ attributes: [LINUX, NIGHTLY], attributesOperator: 'OR' }))
    ).toBe('&filter.any.compositeAttribute=platform%3Alinux%2Cnightly');
  });

  it('never leaves out a launch of the rule because of a comma', () => {
    expect(getAttributesFilter(makeRule({ attributes: [LINUX, COMMA] }))).toBe(
      '&filter.has.compositeAttribute=platform%3Alinux'
    );
    expect(
      getAttributesFilter(makeRule({ attributes: [LINUX, COMMA], attributesOperator: 'OR' }))
    ).toBe('');
  });
});

describe('a new rule', () => {
  it('takes the bot of the first rule that has one, and compares by the name alone', () => {
    const source = findTokenSource([
      makeRule({ ruleName: 'No bot', details: { apiKey: ' ' } }),
      makeRule({
        ruleName: 'With a bot',
        details: { apiKey: '2:bot', comparedBy: ['platform'], analysisQuietMinutes: 7 },
      }),
    ]);
    expect(source?.ruleName).toBe('With a bot');
    expect(createRule(source).ruleDetails).toMatchObject({
      apiKey: '2:bot',
      comparedBy: [],
      analysisQuietMinutes: 7,
    });
    expect(createRule().ruleDetails.apiKey).toBe('');
  });

  it('gets a name ReportPortal can keep when it is a copy', () => {
    expect(copyRule(makeRule())).toMatchObject({ ruleName: 'Nightly copy' });
    expect(copyRule(makeRule())).not.toHaveProperty('id');
    const { ruleName } = copyRule(makeRule({ ruleName: 'я'.repeat(NAME_LIMIT) }));
    expect(ruleName).toBe(`${'я'.repeat(50)} copy`);
  });
});

describe('findMistakes', () => {
  it('finds nothing in a good rule', () => {
    expect(findMistakes(makeRule(), '')).toEqual({});
    expect(findMistakes(makeRule({ details: { chatId: '@channel' } }), '')).toEqual({});
  });

  it('names every field that cannot be saved', () => {
    const rule = makeRule({
      ruleName: ' ',
      attributes: [{ key: 'platform', value: '' }],
      details: { chatId: 'chat', apiKey: '', condition: 'x' },
    });
    expect(Object.keys(findMistakes(rule, 'x is unknown')).sort()).toEqual(
      ['apiKey', 'attributes', 'chatId', 'condition', 'ruleName'].sort()
    );
    expect(findMistakes(makeRule({ ruleName: 'a'.repeat(NAME_LIMIT + 1) }), '').ruleName).toContain(
      '55'
    );
  });
});

describe('options of Telegram', () => {
  it.each([
    ['disable_notification', true],
    ['message_thread_id', 12],
    ['text', 'a:b'],
    ['quoted', '12'],
    ['spaces', ' x '],
    ['link_preview_options', { is_disabled: true }],
  ])('reads %s as it was written', (name, value) => {
    expect(parseOption(formatOption([name, value]))).toEqual([name, value]);
  });

  it('switches on a name alone and keeps a number JavaScript cannot hold', () => {
    expect(parseOption('protect_content')).toEqual(['protect_content', true]);
    expect(parseOption('id:12345678901234567890')).toEqual(['id', '12345678901234567890']);
  });
});

describe('the choices of ReportPortal', () => {
  it('all have a condition to begin with', () => {
    expect(Object.keys(CONDITIONS).sort()).toEqual(Object.keys(SEND_CASES).sort());
  });

  it('are described with the launches of the rule', () => {
    const describeCase = (sendCase: string) => `<${sendCase}>`;
    const rule = makeRule({ attributes: [LINUX, NIGHTLY], attributesOperator: 'OR' });
    expect(describeRule(rule, describeCase)).toBe(
      'All launches · platform:linux or nightly · <always>'
    );
    expect(
      describeRule(
        makeRule({ launchNames: ['Web'], details: { condition: '{x} > 0' } }),
        describeCase
      )
    ).toBe('Web · {x} > 0');
  });
});
