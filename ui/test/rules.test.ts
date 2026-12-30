import { describe, expect, it } from 'vitest';

import { getAttributesFilter, isLaunchOfRule } from '../src/components/rules/launches';
import { formatOption, parseOption } from '../src/components/rules/options';
import {
  copyRule,
  createRule,
  describeRule,
  findMistakes,
  findTokenSource,
  findTwin,
  hasSameSettings,
  NAME_LIMIT,
} from '../src/components/rules/rule';
import {
  CONDITIONS,
  findCondition,
  findLabel,
  getCheckedCondition,
  leavesPassedOut,
  SEND_CASES,
} from '../src/components/rules/sendCase';
import { Rule } from '../src/components/rules/types';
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
        details: { apiKey: '2:bot', comparedBy: ['platform'] },
      }),
    ]);
    expect(source?.ruleName).toBe('With a bot');
    expect(createRule(source).ruleDetails).toMatchObject({
      apiKey: '2:bot',
      comparedBy: [],
    });
    expect(createRule().ruleDetails.apiKey).toBe('');
  });

  it('does not report by itself, whatever it is made from', () => {
    [createRule(), createRule(makeRule()), copyRule(makeRule(), [])].forEach(({ ruleDetails }) =>
      expect(ruleDetails.automatic).toBeUndefined()
    );
  });

  it('gets a name ReportPortal can keep when it is a copy', () => {
    expect(copyRule(makeRule(), [])).toMatchObject({ ruleName: 'Nightly copy' });
    expect(copyRule(makeRule(), [])).not.toHaveProperty('id');
    const { ruleName } = copyRule(makeRule({ ruleName: 'я'.repeat(NAME_LIMIT) }), []);
    expect(ruleName).toBe(`${'я'.repeat(50)} copy`);
  });

  it('gets the first name that no other rule has when it is a copy', () => {
    const copy = (name: string, names: string[]) =>
      copyRule(makeRule({ ruleName: name }), names).ruleName;
    expect(copy('Nightly', ['Nightly', 'nightly COPY'])).toBe('Nightly copy 2');
    expect(copy('Nightly', ['Nightly copy', 'Nightly copy 2', 'Nightly copy 4'])).toBe(
      'Nightly copy 3'
    );
    const long = '🟢'.repeat(NAME_LIMIT);
    expect(copy(long, [`${'🟢'.repeat(50)} copy`])).toBe(`${'🟢'.repeat(48)} copy 2`);
  });
});

describe('findTwin', () => {
  /** A rule as service-api returns it: with extra fields and in another order. */
  const fromServer = ({ ruleDetails, launchNames, attributes, ...rule }: Rule) =>
    ({
      ...Object.fromEntries(Object.entries(rule).reverse()),
      recipients: [],
      ruleDetails: Object.fromEntries(Object.entries(ruleDetails).reverse()),
      attributes: [...attributes].reverse(),
      launchNames: [...launchNames].reverse(),
    } as unknown as Rule);

  it('looks at the texts of a triage only when that is on', () => {
    const saved = makeRule();
    const withTexts = (triage?: boolean) =>
      makeRule({ id: 2, details: { triage, triageText: '/check', triageReply: 'Done' } });
    expect(findTwin([saved], withTexts())).toBe(saved);
    expect(findTwin([saved], withTexts(true))).toBeUndefined();
    expect(findTwin([withTexts(true)], { ...withTexts(true), id: 3 })).toBeTruthy();
  });

  it('finds a rule of the server for one that is made in the form', () => {
    const saved = fromServer({
      ...createRule(),
      id: 1,
      ruleName: 'Saved',
      ruleDetails: { chatId: '-1', apiKey: 'enc:one', messageTemplate: 'Hi' },
    });
    const made = createRule();
    made.ruleDetails = {
      ...made.ruleDetails,
      chatId: '-1',
      apiKey: '1:typed',
      messageTemplate: 'Hi',
    };
    expect(findTwin([saved], made)).toBe(saved);
    const { comparedBy, ...old } = saved.ruleDetails;
    const compared = { ...made, ruleDetails: { ...made.ruleDetails, comparedBy: ['platform'] } };
    expect(findTwin([{ ...saved, ruleDetails: old }], compared)).toBeTruthy();
    expect(
      findTwin([{ ...saved, ruleDetails: { ...old, comparedBy: ['branch'] } }], compared)
    ).toBeUndefined();
  });

  const rule = makeRule({
    id: 1,
    launchNames: ['Web', 'Desktop'],
    attributes: [LINUX, NIGHTLY],
    details: { telegramOptions: { protect_content: true } },
  });
  /** The same rule as the form creates it: in another order and with empty settings. */
  const { automatic, chatId, ...rest } = rule.ruleDetails;
  const twin = {
    ...rule,
    id: 2,
    ruleName: 'Another',
    enabled: false,
    launchNames: ['Desktop', 'Web'],
    attributes: [NIGHTLY, LINUX],
    ruleDetails: { ...rest, timeZone: undefined, chatId },
  };

  it('finds a rule that differs by the name and the switches alone, but not the rule itself', () => {
    expect(findTwin([rule], twin)).toBe(rule);
    expect(findTwin([rule], { ...rule, ruleName: 'Renamed' })).toBeUndefined();
  });

  it.each([
    ['chat', { ruleDetails: { ...twin.ruleDetails, chatId: '-2002' } }],
    ['message', { ruleDetails: { ...twin.ruleDetails, messageTemplate: 'Bye' } }],
    ['condition', { ruleDetails: { ...twin.ruleDetails, condition: '{number} > 1' } }],
    ['choice of ReportPortal', { sendCase: 'failed' }],
    ['launches', { launchNames: ['Web'] }],
    ['attributes', { attributes: [LINUX] }],
    ['way to match them', { attributesOperator: 'OR' }],
  ])('does not take a rule with another %s for the same', (name, changes) => {
    expect(findTwin([rule], { ...twin, ...changes })).toBeUndefined();
  });
});

describe('findMistakes', () => {
  it('does not mind the condition of a rule that is sent only by hand', () => {
    const rule = makeRule({ details: { automatic: undefined, condition: 'x' } });
    expect(findMistakes(rule, 'x is unknown')).toEqual({});
  });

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

describe('the settings of a rule', () => {
  const rule = makeRule({ launchNames: ['a', 'b'], details: { triage: true } });

  it('are the same however they are written', () => {
    const { ruleDetails } = rule;
    const same = { ...rule, launchNames: ['b', 'a'] };
    expect(hasSameSettings(rule, same)).toBe(true);
    const written = { triageReply: '', telegramOptions: {}, language: undefined, ...ruleDetails };
    expect(hasSameSettings(rule, { ...rule, ruleDetails: written })).toBe(true);
    const reversed = Object.fromEntries(Object.entries(ruleDetails).reverse());
    expect(hasSameSettings(rule, { ...rule, ruleDetails: reversed })).toBe(true);
  });

  it('are not the same when they do different things', () => {
    const { ruleDetails } = rule;
    [
      { ...rule, ruleName: 'Other' },
      { ...rule, launchNames: ['a'] },
      { ...rule, ruleDetails: { ...ruleDetails, comparedBy: undefined } },
      { ...rule, ruleDetails: { ...ruleDetails, triageReply: 'Done' } },
    ].forEach((other) => expect(hasSameSettings(rule, other)).toBe(false));
  });
});

describe('the bot token', () => {
  const check = (apiKey: string) =>
    findMistakes(makeRule({ details: { apiKey } }), '').apiKey || '';

  it('has to look like one, spaces around it aside', () => {
    ['abc', 'bot1:abc', '1:', '1:a b', 'https://t.me/bot'].forEach((token) =>
      expect(check(token)).toMatch(/^This is not a whole token/)
    );
    expect(check(' 1234567890:AAE-x_9 ')).toBe('');
    expect(check('enc:anything')).toBe('');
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

  it.each(['constructor', 'later'])('may be one the page does not know: %s', (sendCase) => {
    expect(findLabel(sendCase)).toBeUndefined();
    expect(findCondition(sendCase)).toBeUndefined();
    expect(getCheckedCondition(makeRule({ sendCase }))).toBeUndefined();
    expect(leavesPassedOut(makeRule({ sendCase }))).toBe(false);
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
    const byHand = makeRule({ details: { automatic: undefined, condition: '{x} > 0' } });
    expect(describeRule(byHand, describeCase)).toBe('All launches · Only by hand');
    const triaged = makeRule({ details: { triage: true, triageText: '/check {link}' } });
    expect(describeRule(triaged, describeCase)).toBe('All launches · <always> · Triage');
    const passed = makeRule({ details: { passedTemplate: 'Fine' } });
    expect(describeRule(passed, describeCase)).toBe(
      'All launches · <always> · own text for passed'
    );
    const cleared = makeRule({ sendCase: 'failed', details: { condition: ' ' } });
    expect(describeRule(cleared, describeCase)).toBe('All launches · <always>');
    expect(describeRule(makeRule({ enabled: false }), describeCase)).toBe(
      'Switched off · All launches · <always>'
    );
  });
});
