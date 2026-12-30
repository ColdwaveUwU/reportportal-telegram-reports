import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';

import { PREVIEW_DELAY } from '../src/components/common/messagePreview';
import { CONDITIONS } from '../src/components/rules/sendCase';
import {
  getButton,
  getField,
  openRule,
  openSettings,
  RULES,
  saveRule,
  setText,
  waitOut,
} from './renderSettings';
import {
  createReportPortal,
  makeLaunch,
  makeRule,
  SERVER_DEFAULTS,
  SERVER_REPLY,
} from './reportPortal';

/** What the request for the reply contains besides the text. */
const SERVER_ASKED = { comparedBy: [], triage: true };

describe('the settings the server has defaults for', () => {
  it('show its defaults in the empty fields and its limit of the length', async () => {
    const portal = createReportPortal({ rules: [makeRule({ details: { language: 'ru' } })] });
    await openRule(portal);
    expect(screen.getByText('20 of 5000 characters')).toBeTruthy();
    expect(getField('Send when auto-analysis is quiet for, minutes').placeholder).toBe('4');
    expect(getField('Wait for it at most, minutes').placeholder).toBe('40');
    expect(screen.getByLabelText<HTMLInputElement>(/^Time zone/).placeholder).toBe('UTC');
    expect(screen.getByLabelText<HTMLInputElement>(/^One line/).placeholder).toBe(
      SERVER_DEFAULTS.failureLine
    );
    const language = screen.getByLabelText<HTMLInputElement>(/^Language/);
    expect(language.value).toBe('ru');
    expect(language.placeholder).toBe('');
  });

  it('are previewed and saved, without the token, the chat and the options in the preview', async () => {
    const portal = createReportPortal({
      rules: [makeRule({ details: { telegramOptions: { protect_content: true } } })],
    });
    await openRule(portal);
    fireEvent.change(screen.getByLabelText(/^Time zone/), { target: { value: '+03:00' } });
    fireEvent.change(screen.getByLabelText(/^Language/), { target: { value: 'ru' } });
    fireEvent.change(screen.getByLabelText(/^One line/), { target: { value: '- {name}' } });
    const added = { timeZone: '+03:00', language: 'ru', failureLine: '- {name}' };
    await waitFor(() => expect(portal.getSent('put', 'previewMessage').pop()).toMatchObject(added));
    portal.getSent('put', 'previewMessage').forEach((asked) => {
      expect(asked).not.toHaveProperty('apiKey');
      expect(asked).not.toHaveProperty('chatId');
      expect(asked).not.toHaveProperty('telegramOptions');
    });
    expect((await saveRule(portal)).ruleDetails).toMatchObject(added);
  });

  it('keep the comparison an old rule works by, and an empty one stays empty', async () => {
    const old = makeRule({ details: { comparedBy: undefined } });
    const portal = createReportPortal({ rules: [old] });
    await openRule(portal);
    expect(getButton('platform ×')).toBeTruthy();
    await userEvent.type(getField('Name'), ' 2');
    expect((await saveRule(portal)).ruleDetails.comparedBy).toEqual(SERVER_DEFAULTS.comparedBy);

    await userEvent.click(getButton('Add a rule'));
    await userEvent.type(getField('Name'), 'New');
    await userEvent.type(getField('Chat'), '-5');
    await userEvent.click(getButton('Create'));
    await waitFor(() =>
      expect(portal.getSent('post', RULES)[0]?.ruleDetails.comparedBy).toEqual([])
    );
  });
});

describe('a rule with settings of a wrong type', () => {
  it('is opened with what the server works by', async () => {
    const rule = makeRule();
    const portal = createReportPortal({
      rules: [{ ...rule, ruleDetails: { ...rule.ruleDetails, comparedBy: 'platform' } } as any],
    });
    await openRule(portal);
    expect(await screen.findByRole('button', { name: 'version? ×' })).toBeTruthy();
  });
});

describe('a new rule', () => {
  it('says which rule its token is from, until the token is changed', async () => {
    await openSettings(createReportPortal());
    await userEvent.click(getButton('Add a rule'));
    expect(screen.getByText('Taken from the rule “Nightly”')).toBeTruthy();
    await userEvent.type(getField('Bot token'), '1');
    expect(screen.queryByText(/^Taken from/)).toBeNull();
  });
});

describe('the auto-report', () => {
  const WAITING = 'Send when auto-analysis is quiet for, minutes';

  it('takes the settings of the time with it and brings them back', async () => {
    const condition = '{number} > 1';
    const portal = createReportPortal({ rules: [makeRule({ details: { condition } })] });
    await openRule(portal);
    const asked = portal.getSent('put', 'previewMessage').length;
    await userEvent.click(getField('Auto-report'));
    expect(screen.getByText(/^The message is sent only by hand/)).toBeTruthy();
    ['When to send', 'Condition', WAITING].forEach((label) =>
      expect(screen.queryByLabelText(label)).toBeNull()
    );
    expect(getButton('Send to the chat of the rule').disabled).toBe(false);
    expect(portal.getSent('put', 'previewMessage')).toHaveLength(asked);

    await userEvent.click(getField('Auto-report'));
    expect(getField('Condition').value).toBe(condition);
    expect(getField(WAITING)).toBeTruthy();
    expect(getButton('Back to the rules')).toBeTruthy();

    await userEvent.click(getField('Auto-report'));
    const { ruleDetails } = await saveRule(portal);
    expect(ruleDetails.condition).toBe(condition);
    expect(ruleDetails).not.toHaveProperty('automatic');
  });

  it('promises nothing for a rule that is off', async () => {
    await openRule(createReportPortal({ rules: [makeRule({ enabled: false })] }));
    expect(screen.getByText(/^The rule is off/)).toBeTruthy();
    expect(screen.queryByText(/^The message is sent when/)).toBeNull();
  });

  it('says that Telegram is off in the project', async () => {
    const switches = { 'notifications.enabled': 'true', 'notifications.telegram.enabled': 'false' };
    await openRule(createReportPortal({ switches }));
    expect(screen.getByText(/^Nothing is sent by itself now/)).toBeTruthy();
  });

  it('does not keep a rule from being saved by a condition it has no use for', async () => {
    const rule = makeRule({ details: { automatic: undefined, condition: 'broken' } });
    const portal = createReportPortal({ rules: [rule] });
    portal.control.holds = ({ url }) => url.endsWith('previewMessage');
    await openSettings(portal);
    await userEvent.click(getButton('Edit'));
    await userEvent.type(getField('Name'), ' 2');
    expect((await saveRule(portal)).ruleName).toBe('Nightly 2');
    portal.release();
    await waitFor(() => expect(portal.held).toHaveLength(0));
    expect(screen.queryByText(/^The condition is not understood/)).toBeNull();
  });
});

describe('the waiting for the auto-analysis', () => {
  it('is nothing to sending by hand, so it need not be saved first', async () => {
    await openRule(createReportPortal());
    setText('Wait for it at most, minutes', '7');
    setText('Send when auto-analysis is quiet for, minutes', '2');
    expect(getButton('Discard changes')).toBeTruthy();
    await waitFor(() => expect(getButton('Send to the chat of the rule').disabled).toBe(false));
  });
});

describe('the chat', () => {
  it('is no reason to ask for the message again', async () => {
    const portal = createReportPortal();
    await openRule(portal);
    const count = () => portal.getSent('put', 'previewMessage').length;
    const before = count();
    setText('Chat', '-1002');
    expect(screen.queryByRole('button', { name: 'Send to the chat of the rule' })).toBeNull();
    setText('Chat', '-1001');
    expect(getButton('Send to the chat of the rule').disabled).toBe(false);
    await waitOut(PREVIEW_DELAY);
    expect(count()).toBe(before);
  });
});

describe('the triage', () => {
  const TEXT = 'Text to copy';
  const REPLY = 'Reply when the triage is done';
  const SEND = 'Send to the chat of the rule';
  const TRIAGE = { triage: true, triageText: '/check {link}', triageReply: 'Done: {name}' };

  it('is off until it is switched on, and gets a text to copy then', async () => {
    const portal = createReportPortal();
    await openRule(portal);
    expect(getField('Triage').checked).toBe(false);
    [TEXT, REPLY].forEach((label) => expect(screen.queryByLabelText(label)).toBeNull());
    expect(screen.queryByText('The reply after the triage')).toBeNull();

    await userEvent.click(getField('Triage'));
    expect(getField(TEXT).value).toBe('Analyze the launch {link}');
    expect(getField(REPLY).value).toBe('');
    expect(await screen.findByText('Default reply / launch 35')).toBeTruthy();
    expect(
      (await screen.findByText('Analyze the launch {link}', { selector: 'code' })).tagName
    ).toBe('CODE');
    expect((await saveRule(portal)).ruleDetails).toMatchObject({
      triage: true,
      triageText: 'Analyze the launch {link}',
    });
  });

  it('shows the reply for the same launch and saves it', async () => {
    const portal = createReportPortal({
      rules: [makeRule({ details: TRIAGE })],
      launches: [makeLaunch(35), makeLaunch(34)],
    });
    await openRule(portal);
    expect(await screen.findByText('Done: {name} / launch 35')).toBeTruthy();
    await userEvent.selectOptions(getField('Preview for the launch'), '34');
    expect(await screen.findByText('Done: {name} / launch 34')).toBeTruthy();

    fireEvent.change(getField(REPLY), { target: { value: 'Ready' } });
    expect(await screen.findByText('Ready / launch 34')).toBeTruthy();
    const asked = portal.getSent('put', 'previewMessage');
    expect(asked.pop()).toEqual({
      ...SERVER_ASKED,
      launchId: '34',
      launchLink: expect.stringMatching(/#demo\/launches\/all\/34$/),
      triageReply: 'Ready',
      reply: true,
    });
    expect((await saveRule(portal)).ruleDetails).toMatchObject({ ...TRIAGE, triageReply: 'Ready' });
  });

  it('asks for a text again only when that text is changed', async () => {
    const portal = createReportPortal({ rules: [makeRule({ details: TRIAGE })] });
    await openRule(portal);
    await screen.findByText('Done: {name} / launch 35');
    const count = (isReply: boolean) =>
      portal.getSent('put', 'previewMessage').filter(({ reply }) => Boolean(reply) === isReply)
        .length;
    const [messages, replies] = [count(false), count(true)];
    fireEvent.change(getField(REPLY), { target: { value: 'Ready' } });
    await screen.findByText('Ready / launch 35');
    expect([count(false), count(true)]).toEqual([messages, replies + 1]);
    fireEvent.change(getField('Message template'), { target: { value: 'Hi' } });
    await screen.findByText(/^Hi \/ launch 35/);
    expect([count(false), count(true)]).toEqual([messages + 1, replies + 1]);
  });

  it('has to be saved before the message is sent, unlike the reply', async () => {
    const portal = createReportPortal({ rules: [makeRule({ details: TRIAGE })] });
    await openRule(portal);
    fireEvent.change(getField(REPLY), { target: { value: 'Ready' } });
    expect(getButton(SEND)).toBeTruthy();
    fireEvent.change(getField(TEXT), { target: { value: '/look' } });
    expect(screen.queryByRole('button', { name: SEND })).toBeNull();
    expect(screen.getByText(/first, then this message can be sent/)).toBeTruthy();
  });

  it('sends the reply as it is shown, by a rule that has the triage saved', async () => {
    const portal = createReportPortal({ rules: [makeRule({ details: TRIAGE })] });
    await openRule(portal);
    fireEvent.change(getField(REPLY), { target: { value: 'Ready' } });
    await screen.findByText('Ready / launch 35');
    await userEvent.click(getButton('Send the reply'));
    expect((await screen.findByRole('status')).textContent).toContain('Sent to the chat');
    expect(portal.getSent('put', 'sendReply')).toMatchObject([
      { launchId: '35', ruleId: '1', text: 'Ready' },
    ]);
    fireEvent.change(getField(REPLY), { target: { value: '' } });
    expect(screen.queryByRole('button', { name: 'Send the reply' })).toBeNull();
    expect(getButton(SEND)).toBeTruthy();
  });

  it('never sends the reply about a launch that is not chosen any more', async () => {
    const portal = createReportPortal({
      rules: [makeRule({ details: TRIAGE })],
      launches: [makeLaunch(35), makeLaunch(34)],
    });
    await openRule(portal);
    await screen.findByText('Done: {name} / launch 35');
    portal.control.holds = ({ url, data }) => url.endsWith('previewMessage') && !data.reply;
    await userEvent.selectOptions(getField('Preview for the launch'), '34');
    expect(getButton('Send the reply').disabled).toBe(true);
    expect(getButton(SEND).disabled).toBe(true);
    expect(await screen.findByText('Done: {name} / launch 34')).toBeTruthy();
    expect(getButton(SEND).disabled).toBe(true);
    await userEvent.click(getButton('Send the reply'));
    expect(portal.getSent('put', 'sendReply')).toMatchObject([{ launchId: '34' }]);
  });

  it('leaves a rule as it was when it is switched on and off again', async () => {
    await openRule(createReportPortal());
    await userEvent.click(getField('Triage'));
    expect(screen.queryByRole('button', { name: SEND })).toBeNull();
    await userEvent.click(getField('Triage'));
    expect(getButton(SEND)).toBeTruthy();
    expect(getButton('Back to the rules')).toBeTruthy();

    /**
     * The rule keeps a changed text, but the message does not depend on it while the triage is off.
     */
    await userEvent.click(getField('Triage'));
    fireEvent.change(getField(TEXT), { target: { value: '/look' } });
    await userEvent.click(getField('Triage'));
    expect(getButton(SEND)).toBeTruthy();
    expect(getButton('Discard changes')).toBeTruthy();
  });

  it('sends no reply until it is saved', async () => {
    await openRule(createReportPortal());
    await userEvent.click(getField('Triage'));
    await screen.findByText('Default reply / launch 35');
    expect(screen.queryByRole('button', { name: 'Send the reply' })).toBeNull();
  });

  it('keeps its texts while it is off, as they are in the rule', async () => {
    const portal = createReportPortal({
      rules: [makeRule({ details: { ...TRIAGE, triageText: '' } })],
    });
    await openRule(portal);
    await userEvent.click(getField('Triage'));
    expect(screen.queryByLabelText(TEXT)).toBeNull();
    expect(screen.queryByText('The reply after the triage')).toBeNull();
    await userEvent.click(getField('Triage'));
    expect(getField(TEXT).value).toBe('');
    expect(getButton('Back to the rules')).toBeTruthy();

    await userEvent.click(getField('Triage'));
    const { ruleDetails } = await saveRule(portal);
    expect(ruleDetails).not.toHaveProperty('triage');
    expect(ruleDetails.triageReply).toBe(TRIAGE.triageReply);
  });

  it('has a ready reply in two languages', async () => {
    const portal = createReportPortal({ rules: [makeRule({ details: TRIAGE })] });
    await openRule(portal);
    await userEvent.click(getButton('Русский'));
    expect(getField(REPLY).value).toMatch(/^✅ <b>Разбор закончен:<\/b>/);
    await userEvent.click(getButton('English'));
    expect(getField(REPLY).value).toBe(SERVER_REPLY);
    await userEvent.click(getButton('Bring back my text'));
    expect(getField(REPLY).value).toBe(TRIAGE.triageReply);
  });
});

describe('when to send', () => {
  it('is named as in ReportPortal, and a choice not known here is kept', async () => {
    const portal = createReportPortal({ rules: [makeRule({ sendCase: 'more75' })] });
    await openRule(portal);
    const choice = getField('When to send');
    expect(choice.value).toBe('more75');
    expect(
      within(choice)
        .getAllByRole('option')
        .map(({ textContent }) => textContent)
    ).toEqual([
      'Always',
      'There are failed tests',
      '> 10% of items have issues',
      '> 20% of items have issues',
      '> 50% of items have issues',
      'Launch has issues',
      'Launch has "To Investigate" items',
      'more75',
      'By a condition of my own',
    ]);
    await userEvent.type(getField('Name'), ' 2');
    expect((await saveRule(portal)).sendCase).toBe('more75');
  });

  it('has a ready choice for failed tests, which is saved as a condition', async () => {
    const portal = createReportPortal();
    await openRule(portal);
    const choice = getField('When to send');
    await userEvent.selectOptions(choice, 'There are failed tests');
    expect(screen.queryByLabelText('Condition')).toBeNull();
    const { sendCase, ruleDetails } = await saveRule(portal);
    expect(sendCase).toBe('always');
    expect(ruleDetails.condition).toBe('{statistics$executions$failed} > 0');
    expect(screen.getByText('All launches · There are failed tests')).toBeTruthy();
  });

  it('shows the ready choice again, and gives its text to an own condition', async () => {
    const condition = '{statistics$executions$failed} > 0';
    await openRule(createReportPortal({ rules: [makeRule({ details: { condition } })] }));
    const choice = getField('When to send');
    expect(choice.value).toBe('failedTests');
    await userEvent.selectOptions(choice, 'By a condition of my own');
    expect(getField('Condition').value).toBe(condition);
    setText('Condition', '1 > 0');
    setText('Condition', condition);
    expect(getField('Condition').value).toBe(condition);
    await userEvent.selectOptions(choice, 'Always');
    await userEvent.selectOptions(choice, 'There are failed tests');
    expect(screen.queryByLabelText('Condition')).toBeNull();
  });

  it('is changed to a condition that says the same as the choice before', async () => {
    const portal = createReportPortal();
    await openRule(portal);
    await userEvent.selectOptions(getField('When to send'), 'failed');
    await userEvent.selectOptions(getField('When to send'), 'By a condition of my own');
    expect(getField('Condition').value).toBe(CONDITIONS.failed);
    expect(await saveRule(portal)).toMatchObject({
      sendCase: 'always',
      ruleDetails: { condition: CONDITIONS.failed },
    });
  });
});
