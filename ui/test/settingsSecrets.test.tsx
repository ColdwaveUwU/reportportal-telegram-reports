import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';

import {
  drawSettings,
  findField,
  getButton,
  getField,
  getRuleSwitch,
  openRule,
  openSettings,
  RULES,
  saveRule,
} from './renderSettings';
import { createReportPortal, encrypt, makeRule } from './reportPortal';

describe('the bot token and the chat', () => {
  const HIDDEN = makeRule({ details: { apiKey: encrypt('1:token'), chatId: encrypt('-1001') } });

  it('get to ReportPortal only encrypted', async () => {
    const portal = createReportPortal();
    await openSettings(portal);
    await userEvent.click(getButton('Add a rule'));
    await userEvent.type(await findField('Name'), 'Fresh');
    await userEvent.type(getField('Chat'), '-1002');
    await userEvent.clear(getField('Bot token'));
    await userEvent.type(getField('Bot token'), '2:other');
    await userEvent.click(getButton('Create'));
    await waitFor(() =>
      expect(portal.getSent('post', RULES)).toMatchObject([
        { ruleDetails: { apiKey: encrypt('2:other'), chatId: encrypt('-1002') } },
      ])
    );
    const saved = portal.requests.filter(({ url }) => !url.endsWith('hideSecrets'));
    expect(JSON.stringify(saved)).not.toMatch(/(?<!enc:)(2:other|-1002)/);
  });

  it('leave the rule unsaved when they are not encrypted', async () => {
    const portal = createReportPortal({ rules: [HIDDEN] });
    await openRule(portal);
    await userEvent.type(getField('Name'), ' 2');
    portal.control.fails = ({ url }) => (url.endsWith('hideSecrets') ? 'No key' : '');
    await userEvent.click(getButton('Save'));
    expect(await screen.findByText('No key')).toBeTruthy();
    expect(portal.getSent('put', RULES)).toEqual([]);
  });

  it('are kept as they are saved, and only the chat is shown', async () => {
    const portal = createReportPortal({ rules: [HIDDEN] });
    await openRule(portal);
    expect(getField('Chat').value).toBe('-1001');
    expect(getField('Bot token').value).toBe('');
    expect(getField('Bot token').placeholder).toMatch(/^Saved/);
    expect(screen.queryByRole('button', { name: 'Show' })).toBeNull();

    await userEvent.type(getField('Bot token'), '2');
    expect(getButton('Show')).toBeTruthy();
    await userEvent.clear(getField('Bot token'));
    await userEvent.type(getField('Name'), ' 2');
    expect((await saveRule(portal)).ruleDetails).toMatchObject(HIDDEN.ruleDetails);
  });

  it('go to a new rule and to a copy without being read', async () => {
    const portal = createReportPortal({ rules: [HIDDEN] });
    await openSettings(portal);
    await userEvent.click(getButton('Add a rule'));
    expect((await findField('Bot token')).value).toBe('');
    expect(screen.getByText('Taken from the rule “Nightly”')).toBeTruthy();
    await userEvent.type(getField('Name'), 'Fresh');
    await userEvent.type(getField('Chat'), '@reports');
    await userEvent.click(getButton('Create'));
    await waitFor(() =>
      expect(portal.getSent('post', RULES)).toMatchObject([
        { ruleDetails: { apiKey: encrypt('1:token'), chatId: encrypt('@reports') } },
      ])
    );
  });

  it('are not asked for by those who only see the rules', async () => {
    const portal = createReportPortal({ rules: [HIDDEN], role: 'MEMBER' });
    render(drawSettings(portal));
    expect(await screen.findByText('Nightly')).toBeTruthy();
    expect(portal.getSent('put', 'showChats')).toEqual([]);
    expect(
      screen.queryByText(/The chat is a number|Enter the chat|The bot token is needed/)
    ).toBeNull();
  });

  it('stay encrypted in a rule that is switched off', async () => {
    const portal = createReportPortal({ rules: [HIDDEN] });
    await openSettings(portal);
    await userEvent.click(getRuleSwitch());
    await waitFor(() => expect(getRuleSwitch().checked).toBe(false));
    expect(portal.getSent('put', RULES)).toEqual([{ ...HIDDEN, enabled: false }]);
    await userEvent.click(getButton('Edit'));
    expect((await findField('Chat')).value).toBe('-1001');
  });

  it('do not take back a switch when the chats are not shown after it', async () => {
    const portal = createReportPortal({ rules: [HIDDEN] });
    await openSettings(portal);
    portal.control.fails = ({ url }) => (url.endsWith('showChats') ? 'No answer' : '');
    await userEvent.click(getRuleSwitch());
    expect(await screen.findByText('No answer')).toBeTruthy();
    expect(getRuleSwitch().checked).toBe(false);
  });

  it('do not encrypt the rules when the chats are not told', async () => {
    const portal = createReportPortal({ rules: [HIDDEN] });
    portal.control.fails = ({ url }) => (url.endsWith('showChats') ? 'No answer' : '');
    await openSettings(portal);
    expect(await screen.findByText('No answer')).toBeTruthy();
    expect(screen.getByText('Nightly')).toBeTruthy();
    expect(screen.queryByText(/The chat is a number|Enter the chat/)).toBeNull();
    await userEvent.click(getRuleSwitch());
    await waitFor(() => expect(getRuleSwitch().checked).toBe(false));
  });

  it.each([undefined, ''])(
    'say nothing of a source when a copy has no token (%s)',
    async (apiKey) => {
      const portal = createReportPortal({ rules: [makeRule({ details: { apiKey } })] });
      await openSettings(portal);
      await userEvent.click(getButton('Copy'));
      expect((await findField('Bot token')).value).toBe('');
      expect(screen.queryByText(/^Taken from/)).toBeNull();
    }
  );

  it('are asked for again when the server cannot read the chat', async () => {
    const portal = createReportPortal({ rules: [HIDDEN], unreadable: true });
    await openSettings(portal);
    expect(await screen.findByText(/^Enter the chat/)).toBeTruthy();
    await userEvent.click(getRuleSwitch());
    await waitFor(() => expect(getRuleSwitch().checked).toBe(false));
    expect(await screen.findByText(/^Enter the chat/)).toBeTruthy();
    await userEvent.click(getButton('Edit'));
    expect((await findField('Chat')).value).toBe('');
  });
});

describe('the token of a new rule', () => {
  it('is the one the first rule has now', async () => {
    const portal = createReportPortal();
    await openSettings(portal);
    portal.state.rules = [makeRule({ ruleName: 'Renamed', details: { apiKey: '2:new' } })];
    await userEvent.click(getButton('Add a rule'));
    expect((await findField('Bot token')).value).toBe('2:new');
    expect(screen.getByText('Taken from the rule “Renamed”')).toBeTruthy();
  });
});
