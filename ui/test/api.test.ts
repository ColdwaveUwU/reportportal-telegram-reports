import { describe, expect, it } from 'vitest';

import {
  changeRule,
  checkCondition,
  fetchLaunches,
  fetchRules,
  findAttributeKeys,
  findAttributeValues,
  sendReport,
  writeSwitches,
} from '../src/components/common/api';
import { Rule } from '../src/components/rules/types';
import { createReportPortal, encrypt, makeRule } from './reportPortal';

/** The fake ReportPortal and what the requests need. */
const createServer = (...given: Parameters<typeof createReportPortal>) => {
  const reportPortal = createReportPortal(...given);
  const { utils } = reportPortal.props;
  return { ...reportPortal, server: { utils, project: reportPortal.state.project } };
};

describe('fetchRules', () => {
  it('returns only the rules of Telegram', async () => {
    const { server } = createServer({
      rules: [makeRule(), makeRule({ id: 2, type: 'email' })],
    });
    expect(await fetchRules(server)).toEqual([makeRule()]);
  });

  it('keeps the order the rules were created in, which the server does not', async () => {
    const { server } = createServer({
      rules: [makeRule({ id: 12 }), makeRule({ id: 3 }), makeRule({ id: 7 })],
    });
    expect((await fetchRules(server)).map(({ id }) => id)).toEqual([3, 7, 12]);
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
    const { server } = createServer({ rules: [rule] });
    const [found] = await fetchRules(server);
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
    const { server } = createServer({
      rules: [
        makeRule({ details: { comparedBy: [] } }),
        makeRule({ id: 2, details: { comparedBy: undefined, condition: ' ' } }),
      ],
    });
    const [empty, absent] = await fetchRules(server);
    expect(empty.ruleDetails.comparedBy).toEqual([]);
    expect(absent.ruleDetails).not.toHaveProperty('comparedBy');
    expect(absent.ruleDetails).not.toHaveProperty('condition');
  });

  it('takes a rule for an automatic one only when the server does', async () => {
    const values = [true, 'true', false, 'false', null, undefined, 1];
    const { server } = createServer({
      rules: values.map((automatic, id) => makeRule({ id, details: { automatic } as any })),
    });
    const rules = await fetchRules(server);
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
      ruleDetails: { chatId: encrypt(5), comparedBy: 'platform' },
    } as any;
    const { server, getSent } = createServer({ rules: [fresh] });
    const rules = await changeRule(server, 1, switchOff);
    expect(getSent('put', 'notification')).toEqual([{ ...fresh, enabled: false }]);
    expect(getSent('put', 'hideSecrets')).toEqual([]);
    expect(rules[0]).toMatchObject({ enabled: false, ruleDetails: { chatId: encrypt(5) } });
  });

  it('encrypts what the rule has as plain text, and does not ask about the rest', async () => {
    const ruleDetails = { apiKey: encrypt('1:token'), chatId: 5, messageTemplate: 'x' };
    const { server, getSent } = createServer({
      rules: [{ ...makeRule(), ruleDetails } as any],
    });
    await changeRule(server, 1, switchOff);
    expect(getSent('put', 'hideSecrets')).toEqual([{ chatId: 5 }]);
    expect(getSent('put', 'notification')).toEqual([
      { ...makeRule(), enabled: false, ruleDetails: { ...ruleDetails, chatId: encrypt(5) } },
    ]);
  });

  it('takes a secret with spaces around it for the encrypted one it is', async () => {
    const ruleDetails = { apiKey: ` ${encrypt('1:token')} `, chatId: `${encrypt(5)}\n` };
    const { server, getSent } = createServer({ rules: [makeRule({ details: ruleDetails })] });
    await changeRule(server, 1, switchOff);
    expect(getSent('put', 'hideSecrets')).toEqual([]);
  });

  it('changes a rule that has no settings yet', async () => {
    const empty = { ...makeRule(), ruleDetails: null } as any;
    const { server, getSent } = createServer({ rules: [empty] });
    await changeRule(server, 1, switchOff);
    expect(getSent('put', 'notification')).toEqual([{ ...empty, enabled: false }]);
  });

  it('refuses when the rule is deleted', async () => {
    const { server, getSent } = createServer({ rules: [] });
    await expect(changeRule(server, 1, switchOff)).rejects.toThrow('no longer');
    expect(getSent('put', 'notification')).toEqual([]);
  });
});

describe('the commands of the plugin', () => {
  it('check a condition without anything else of the rule', async () => {
    const { server, getSent } = createServer();
    expect(await checkCondition(server, 'broken')).toBe('broken is unknown');
    expect(await checkCondition(server, '{fixed} > 0')).toBe('');
    expect(getSent('put', 'previewMessage')[0]).toEqual({ condition: 'broken' });
  });

  it('send a report and tell the reason when it is refused', async () => {
    const { server, getSent } = createServer();
    expect(await sendReport(server, '35', '1', { template: 'Text' })).toContain('"Nightly"');
    expect(getSent('put', 'sendReport')[0]).toMatchObject({
      launchId: '35',
      ruleId: '1',
      template: 'Text',
      launchLink: expect.stringContaining('#demo/launches/all/35'),
    });
    const utils = { ...server.utils, fetch: async () => ({ sent: [], failed: { A: '403' } }) };
    const refusing = { ...server, utils };
    await expect(sendReport(refusing as any, '35', '1', { text: '' })).rejects.toThrow('A: 403');
  });
});

describe('the search of attributes', () => {
  it('passes any characters to ReportPortal', async () => {
    const { server, requests } = createServer();
    await findAttributeKeys(server, 'a&b');
    await findAttributeValues(server, 'a b', '50%');
    expect(requests.map(({ url }) => url.split('?')[1])).toEqual([
      'filter.cnt.attributeKey=a%26b',
      'filter.eq.attributeKey=a%20b&filter.cnt.attributeValue=50%25',
    ]);
  });
});

describe('the launches', () => {
  it('are the finished ones, the latest first, and of no ids', async () => {
    const { server, requests } = createServer();
    await fetchLaunches(server, '&filter.eq.name=Web', 2);
    const { pathname, searchParams } = new URL(requests[0].url, 'http://localhost');
    expect(pathname).toBe('/api/v1/demo/launch');
    expect(Object.fromEntries(searchParams)).toEqual({
      'page.page': '2',
      'page.size': '30',
      'page.sort': 'startTime,number,DESC',
      'filter.ne.status': 'IN_PROGRESS',
      'filter.eq.name': 'Web',
    });
  });
});

describe('the switches of the project', () => {
  it('are told back as they are sent', async () => {
    const { server, getSent } = createServer();
    const changes = { configuration: { attributes: { a: 'true' } } };
    expect(await writeSwitches(server, { a: 'true' })).toEqual(changes);
    expect(getSent('put', 'project')).toEqual([changes]);
  });
});
