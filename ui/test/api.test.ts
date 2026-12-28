import { describe, expect, it } from 'vitest';

import {
  changeRule,
  checkCondition,
  fetchRules,
  findAttributeKeys,
  findAttributeValues,
  sendReport,
} from '../src/components/common/api';
import { Rule } from '../src/components/common/types';
import { createReportPortal, hide, makeRule } from './reportPortal';

describe('fetchRules', () => {
  it('returns only the rules of Telegram', async () => {
    const { props } = createReportPortal({
      rules: [makeRule(), makeRule({ id: 2, type: 'email' })],
    });
    expect(await fetchRules(props.utils, 'demo')).toEqual([makeRule()]);
  });

  it('keeps the order the rules were created in, which the server does not', async () => {
    const { props } = createReportPortal({
      rules: [makeRule({ id: 12 }), makeRule({ id: 3 }), makeRule({ id: 7 })],
    });
    expect((await fetchRules(props.utils, 'demo')).map(({ id }) => id)).toEqual([3, 7, 12]);
  });

  it('brings settings of any type to those of the form', async () => {
    const ruleDetails = {
      chatId: -1001,
      apiKey: 12,
      messageTemplate: 7,
      condition: 0,
      timeZone: 3,
      language: null,
      comparedBy: 'platform',
      analysisQuietMinutes: '5',
      analysisLimitMinutes: 'soon',
      telegramOptions: 'loud',
      automatic: 'yes',
      triage: ' true ',
      triageText: 5,
      triageReply: null,
    };
    const rule = { ...makeRule(), launchNames: null, attributes: null, ruleDetails } as any;
    const { props } = createReportPortal({ rules: [rule] });
    const [found] = await fetchRules(props.utils, 'demo');
    expect(found.launchNames).toEqual([]);
    expect(found.attributes).toEqual([]);
    expect(found.ruleDetails).toEqual({
      chatId: '-1001',
      apiKey: '12',
      messageTemplate: '7',
      condition: '0',
      timeZone: '3',
      analysisQuietMinutes: 5,
      triage: true,
      triageText: '5',
    });
  });

  it('keeps an empty comparison and tells it from an absent one', async () => {
    const { props } = createReportPortal({
      rules: [
        makeRule({ details: { comparedBy: [] } }),
        makeRule({ id: 2, details: { comparedBy: undefined, condition: ' ' } }),
      ],
    });
    const [empty, absent] = await fetchRules(props.utils, 'demo');
    expect(empty.ruleDetails.comparedBy).toEqual([]);
    expect(absent.ruleDetails).not.toHaveProperty('comparedBy');
    expect(absent.ruleDetails).not.toHaveProperty('condition');
  });

  it('takes a rule for an automatic one only when the server does', async () => {
    const values = [true, 'true', false, 'false', null, undefined, 1];
    const { props } = createReportPortal({
      rules: values.map((automatic, id) => makeRule({ id, details: { automatic } as any })),
    });
    const rules = await fetchRules(props.utils, 'demo');
    expect(rules.map(({ ruleDetails }) => ruleDetails.automatic)).toEqual([
      true,
      true,
      ...Array(5).fill(undefined),
    ]);
  });
});

describe('changeRule', () => {
  const switchOff = (rule: Rule) => ({ ...rule, enabled: false });

  it('sends the rule as the server has it now, with nothing else changed', async () => {
    const fresh = {
      ...makeRule(),
      ruleDetails: { chatId: hide(5), comparedBy: 'platform' },
    } as any;
    const { props, getSent } = createReportPortal({ rules: [fresh] });
    const rules = await changeRule(props.utils, 'demo', 1, switchOff);
    expect(getSent('put', 'notification')).toEqual([{ ...fresh, enabled: false }]);
    expect(getSent('put', 'hideSecrets')).toEqual([]);
    expect(rules[0]).toMatchObject({ enabled: false, ruleDetails: { chatId: hide(5) } });
  });

  it('encrypts what the rule has as plain text, and does not ask about the rest', async () => {
    const ruleDetails = { apiKey: hide('1:token'), chatId: 5, messageTemplate: 'x' };
    const { props, getSent } = createReportPortal({
      rules: [{ ...makeRule(), ruleDetails } as any],
    });
    await changeRule(props.utils, 'demo', 1, switchOff);
    expect(getSent('put', 'hideSecrets')).toEqual([{ chatId: 5 }]);
    expect(getSent('put', 'notification')).toEqual([
      { ...makeRule(), enabled: false, ruleDetails: { ...ruleDetails, chatId: hide(5) } },
    ]);
  });

  it('changes a rule that has no settings yet', async () => {
    const empty = { ...makeRule(), ruleDetails: null } as any;
    const { props, getSent } = createReportPortal({ rules: [empty] });
    await changeRule(props.utils, 'demo', 1, switchOff);
    expect(getSent('put', 'notification')).toEqual([{ ...empty, enabled: false }]);
  });

  it('refuses when the rule is deleted', async () => {
    const { props, getSent } = createReportPortal({ rules: [] });
    await expect(changeRule(props.utils, 'demo', 1, switchOff)).rejects.toThrow('no longer');
    expect(getSent('put', 'notification')).toEqual([]);
  });
});

describe('the commands of the plugin', () => {
  it('check a condition without anything else of the rule', async () => {
    const { props, getSent } = createReportPortal();
    expect(await checkCondition(props.utils, 'demo', 'broken')).toBe('broken is unknown');
    expect(await checkCondition(props.utils, 'demo', '{fixed} > 0')).toBe('');
    expect(getSent('put', 'previewMessage')[0]).toEqual({ condition: 'broken' });
  });

  it('send a report and tell the reason when it is refused', async () => {
    const { props, getSent } = createReportPortal();
    expect(await sendReport(props.utils, 'demo', '35', '1', { template: 'Text' })).toContain(
      '"Nightly"'
    );
    expect(getSent('put', 'sendReport')[0]).toMatchObject({
      launchId: '35',
      ruleId: '1',
      template: 'Text',
      launchLink: expect.stringContaining('#demo/launches/all/35'),
    });
    const refusing = { ...props.utils, fetch: async () => ({ sent: [], failed: { A: '403' } }) };
    await expect(sendReport(refusing as any, 'demo', '35', '1', { text: '' })).rejects.toThrow(
      'A: 403'
    );
  });
});

describe('the search of attributes', () => {
  it('passes any characters to ReportPortal', async () => {
    const { props, requests } = createReportPortal();
    await findAttributeKeys(props.utils, 'demo', 'a&b');
    await findAttributeValues(props.utils, 'demo', 'a b', '50%');
    expect(requests.map(({ url }) => url.split('?')[1])).toEqual([
      'filter.cnt.attributeKey=a%26b',
      'filter.eq.attributeKey=a%20b&filter.cnt.attributeValue=50%25',
    ]);
  });
});
