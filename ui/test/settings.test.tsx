import { act, cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';

import {
  drawSettings,
  findField,
  getButton,
  getField,
  openRule,
  openSettings,
  saveRule,
} from './renderSettings';
import { createReportPortal, hide, makeRule } from './reportPortal';

const SWITCH = 'Send messages about launches to Telegram';
const RULES = 'settings/notification';

const getRuleSwitch = () => screen.getByRole<HTMLInputElement>('checkbox', { name: /is active/ });

const getAutoReport = (rule = 'Nightly') => getField(`Auto-report of the rule ${rule}`);

describe('the switch of Telegram', () => {
  it('asks before it switches on the notifications of the whole project (6)', async () => {
    const portal = createReportPortal({
      switches: { 'notifications.enabled': 'false', 'notifications.telegram.enabled': 'false' },
    });
    await openSettings(portal);
    await userEvent.click(getField(SWITCH));
    expect(screen.getByRole('alert').textContent).toContain('e-mail');
    expect(portal.getSent('put', 'project')).toEqual([]);

    await userEvent.click(getButton('Leave off'));
    expect(screen.queryByRole('alert')).toBeNull();
    expect(portal.getSent('put', 'project')).toEqual([]);

    await userEvent.click(getField(SWITCH));
    await userEvent.click(getButton('Switch all on'));
    expect(portal.getSent('put', 'project')).toEqual([
      {
        configuration: {
          attributes: { 'notifications.enabled': 'true', 'notifications.telegram.enabled': 'true' },
        },
      },
    ]);
  });

  it('changes only its own attribute when the others are on (6)', async () => {
    const portal = createReportPortal({
      switches: { 'notifications.enabled': 'true', 'notifications.telegram.enabled': 'false' },
    });
    await openSettings(portal);
    await userEvent.click(getField(SWITCH));
    expect(portal.getSent('put', 'project')).toEqual([
      { configuration: { attributes: { 'notifications.telegram.enabled': 'true' } } },
    ]);
  });

  it('is on in a project where it was never touched, and can be switched off', async () => {
    const portal = createReportPortal({ switches: { 'notifications.enabled': 'true' } });
    await openSettings(portal);
    expect(getField(SWITCH).checked).toBe(true);
    await userEvent.click(getField(SWITCH));
    expect(portal.getSent('put', 'project')).toEqual([
      { configuration: { attributes: { 'notifications.telegram.enabled': 'false' } } },
    ]);
  });
});

describe('the switch of a rule', () => {
  it('lets nobody open the rule with the old switch while it works (3)', async () => {
    const portal = createReportPortal();
    await openSettings(portal);
    portal.control.holds = ({ method }) => method === 'put';
    await userEvent.click(getRuleSwitch());
    await waitFor(() => expect(portal.held).not.toHaveLength(0));
    ['Edit', 'Copy', 'Delete', 'Add a rule'].forEach((name) =>
      expect(getButton(name).disabled).toBe(true)
    );
    await userEvent.click(getButton('Edit'));
    expect(screen.queryByLabelText('Name')).toBeNull();

    portal.control.holds = () => false;
    portal.release();
    await waitFor(() => expect(getButton('Edit').disabled).toBe(false));
    expect(getRuleSwitch().checked).toBe(false);
    await userEvent.click(getButton('Edit'));
    await userEvent.type(getField('Name'), ' 2');
    await userEvent.click(getButton('Save'));
    await waitFor(() =>
      expect(portal.getSent('put', RULES).pop()).toMatchObject({
        ruleName: 'Nightly 2',
        enabled: false,
      })
    );
  });

  it('keeps what a colleague has changed since the tab was opened (9)', async () => {
    const portal = createReportPortal();
    await openSettings(portal);
    const changed = makeRule({
      ruleName: 'Renamed',
      details: { messageTemplate: 'New text', apiKey: hide('1:token'), chatId: hide('-1001') },
    });
    portal.state.rules = [changed];
    await userEvent.click(getRuleSwitch());
    await screen.findByText('Renamed');
    expect(portal.getSent('put', RULES)).toEqual([{ ...changed, enabled: false }]);
  });
});

describe('the auto-report of a rule', () => {
  it('is switched in the list, and nothing else in the rule is', async () => {
    const { automatic, ...ruleDetails } = makeRule({
      details: { apiKey: hide('1:token'), chatId: hide('-1001'), condition: '{number} > 1' },
    }).ruleDetails;
    const rule = { ...makeRule(), ruleDetails };
    const portal = createReportPortal({ rules: [rule] });
    await openSettings(portal);
    expect(screen.getByText('All launches · Only by hand')).toBeTruthy();
    expect(getAutoReport().checked).toBe(false);
    await userEvent.click(getAutoReport());
    expect(await screen.findByText('All launches · {number} > 1')).toBeTruthy();
    expect(getAutoReport().checked).toBe(true);
    expect(getRuleSwitch().checked).toBe(true);
    await userEvent.click(getAutoReport());
    expect(await screen.findByText('All launches · Only by hand')).toBeTruthy();
    expect(getAutoReport().checked).toBe(false);
    expect(portal.getSent('put', RULES)).toEqual([
      { ...rule, ruleDetails: { ...ruleDetails, automatic: true } },
      rule,
    ]);
  });

  it('is not to be chosen for a rule that is off, nor by those who only see the rules', async () => {
    const off = createReportPortal({ rules: [makeRule({ enabled: false })] });
    await openSettings(off);
    expect(getAutoReport().disabled).toBe(true);
    cleanup();
    render(drawSettings(createReportPortal({ role: 'MEMBER' })));
    expect(await screen.findByText('Nightly')).toBeTruthy();
    expect(getAutoReport().disabled).toBe(true);
  });

  it('keeps the focus of the keyboard and does not take a second press while it is saved', async () => {
    const portal = createReportPortal();
    await openSettings(portal);
    portal.control.holds = ({ method }) => method === 'put';
    getAutoReport().focus();
    await userEvent.keyboard(' ');
    await waitFor(() => expect(portal.held).toHaveLength(1));
    /** A browser takes the focus from a disabled element, which is not to be seen here. */
    [getAutoReport(), getRuleSwitch(), getField(SWITCH)].forEach((box) => {
      expect(box.disabled).toBe(false);
      expect(box.getAttribute('aria-disabled')).toBe('true');
    });
    await userEvent.keyboard(' ');
    expect(document.activeElement).toBe(getAutoReport());
    portal.control.holds = () => false;
    portal.release();
    await waitFor(() => expect(getButton('Edit').disabled).toBe(false));
    expect(getAutoReport().getAttribute('aria-disabled')).toBe('false');
    expect(getAutoReport().checked).toBe(false);
    expect(document.activeElement).toBe(getAutoReport());
    expect(portal.getSent('put', RULES)).toHaveLength(1);
  });

  it('is not switched on over a condition that is not understood', async () => {
    const portal = createReportPortal({ rules: [makeRule({ details: { automatic: undefined } })] });
    await openSettings(portal);
    /** Written by a colleague after the list was read. */
    portal.state.rules = [
      makeRule({ details: { automatic: undefined, condition: '{number} > broken' } }),
    ];
    await userEvent.click(getAutoReport());
    expect(
      await screen.findByText(/^Auto-report is not .*: broken is unknown\. Edit/)
    ).toBeTruthy();
    expect(getAutoReport().checked).toBe(false);
    expect(portal.getSent('put', RULES)).toEqual([]);
  });

  it('is switched off whatever the condition is', async () => {
    const rule = makeRule({ details: { condition: '{number} > broken' } });
    const portal = createReportPortal({ rules: [rule] });
    await openSettings(portal);
    await userEvent.click(getAutoReport());
    await waitFor(() => expect(getAutoReport().checked).toBe(false));
  });

  it('is shown as ReportPortal has it after it is switched', async () => {
    const rule = makeRule({ details: { automatic: undefined } });
    const portal = createReportPortal({ rules: [rule] });
    await openSettings(portal);
    portal.control.holds = ({ method, url }) =>
      method === 'get' && url.endsWith(RULES) && portal.getSent('put', RULES).length > 0;
    await userEvent.click(getAutoReport());
    await waitFor(() => expect(portal.held).toHaveLength(1));
    expect(getAutoReport().checked).toBe(true);
    portal.state.rules = [rule];
    portal.release();
    await waitFor(() => expect(getAutoReport().checked).toBe(false));
  });

  it('is off in every new rule until it is switched on', async () => {
    const portal = createReportPortal();
    await openSettings(portal);
    await userEvent.click(getButton('Copy'));
    await userEvent.type(await findField('Message template'), ' too');
    await userEvent.click(getButton('Create'));
    await screen.findByText('Nightly copy');
    await userEvent.click(getButton('Add a rule'));
    await userEvent.type(await findField('Name'), 'Fresh');
    await userEvent.type(getField('Chat'), '-1002');
    expect(getField('Auto-report').checked).toBe(false);
    await userEvent.click(getField('Auto-report'));
    await userEvent.click(getButton('Create'));
    await screen.findByText('Fresh');
    expect(['Nightly', 'Nightly copy', 'Fresh'].map((name) => getAutoReport(name).checked)).toEqual(
      [true, false, true]
    );
  });
});

describe('a rule a colleague has changed', () => {
  const CHANGED = makeRule({ ruleName: 'Renamed', details: { messageTemplate: 'New text' } });

  it.each(['Edit', 'Copy'])('is opened by "%s" as it is now', async (action) => {
    const portal = createReportPortal();
    await openSettings(portal);
    portal.state.rules = [CHANGED];
    await userEvent.click(getButton(action));
    expect((await findField('Message template')).value).toBe('New text');
    expect(getField('Name').value).toBe(action === 'Edit' ? 'Renamed' : 'Renamed copy');
  });

  it('is replaced only when the user saves again', async () => {
    const portal = createReportPortal();
    await openRule(portal);
    await userEvent.type(getField('Name'), ' 2');
    portal.state.rules = [CHANGED];
    await userEvent.click(getButton('Save'));
    expect(await screen.findByText(/^The rule has changed since you opened it/)).toBeTruthy();
    expect(portal.getSent('put', RULES)).toEqual([]);
    expect(getField('Name').value).toBe('Nightly 2');

    expect(await saveRule(portal)).toMatchObject({
      ruleName: 'Nightly 2',
      ruleDetails: { messageTemplate: 'Hello' },
    });
  });

  it('is noticed when it is changed while the secrets are encrypted', async () => {
    const portal = createReportPortal();
    await openRule(portal);
    await userEvent.type(getField('Name'), ' 2');
    portal.control.holds = ({ url }) => url.endsWith('hideSecrets');
    await userEvent.click(getButton('Save'));
    await waitFor(() => expect(portal.held).toHaveLength(1));
    portal.state.rules = [CHANGED];
    portal.release();
    expect(await screen.findByText(/^The rule has changed since you opened it/)).toBeTruthy();
    expect(portal.getSent('put', RULES)).toEqual([]);
  });

  it('is not taken for changed when only its chat is encrypted anew', async () => {
    const saved = (mark: string) =>
      makeRule({ details: { apiKey: hide('1:token'), chatId: `enc:${mark}` } });
    const portal = createReportPortal({ rules: [saved('-1001')] });
    await openRule(portal);
    await userEvent.type(getField('Name'), ' 2');
    portal.state.rules = [saved('=-1001')];
    portal.state.chats = { 'enc:=-1001': '-1001' };
    expect(await saveRule(portal)).toMatchObject({ ruleName: 'Nightly 2' });
  });

  it('gives its new token to the one that replaces it, unless another is typed', async () => {
    const withToken = (token: string) =>
      makeRule({ details: { apiKey: hide(token), chatId: hide('-1001') } });
    const replace = async (portal: ReturnType<typeof createReportPortal>) => {
      const { state } = portal;
      state.rules = [withToken('2:new')];
      await userEvent.click(getButton('Save'));
      expect(await screen.findByText(/^The rule has changed since you opened it/)).toBeTruthy();
      return (await saveRule(portal)).ruleDetails.apiKey;
    };
    const portal = createReportPortal({ rules: [withToken('1:revoked')] });
    await openRule(portal);
    await userEvent.type(getField('Name'), ' 2');
    expect(await replace(portal)).toBe(hide('2:new'));

    cleanup();
    const another = createReportPortal({ rules: [withToken('1:revoked')] });
    await openRule(another);
    await userEvent.type(getField('Bot token'), '3:typed');
    expect(await replace(another)).toBe(hide('3:typed'));
  });

  it('stays switched off when it is replaced', async () => {
    const portal = createReportPortal();
    await openRule(portal);
    await userEvent.type(getField('Name'), ' 2');
    portal.state.rules = [makeRule({ enabled: false })];
    await userEvent.click(getButton('Save'));
    expect(await screen.findByText(/^The rule has changed since you opened it/)).toBeTruthy();
    expect(screen.getByText(/^The rule is off/)).toBeTruthy();
    expect(await saveRule(portal)).toMatchObject({ ruleName: 'Nightly 2', enabled: false });
  });

  it('is not taken for changed when the server only orders it otherwise', async () => {
    const lists = {
      launchNames: ['Web', 'Desktop Tests'],
      attributes: [{ value: 'nightly' }, { key: 'os', value: 'mac' }],
    };
    const portal = createReportPortal({ rules: [makeRule(lists)] });
    await openRule(portal);
    await userEvent.type(getField('Name'), ' 2');
    portal.state.rules = [
      makeRule({
        launchNames: ['Desktop Tests', 'Web'],
        attributes: [
          { key: 'os', value: 'mac' },
          { key: null, value: 'nightly' },
        ],
      }),
    ];
    expect(await saveRule(portal)).toMatchObject({ ruleName: 'Nightly 2', ...lists });
  });

  it('is named when it is deleted', async () => {
    const portal = createReportPortal();
    await openSettings(portal);
    portal.state.rules = [];
    await userEvent.click(getButton('Edit'));
    expect(await screen.findByText('The rule is no longer in the project')).toBeTruthy();
    expect(screen.queryByText('Nightly')).toBeNull();
  });
});

describe('the bot token and the chat', () => {
  const HIDDEN = makeRule({ details: { apiKey: hide('1:token'), chatId: hide('-1001') } });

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
        { ruleDetails: { apiKey: hide('2:other'), chatId: hide('-1002') } },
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
        { ruleDetails: { apiKey: hide('1:token'), chatId: hide('@reports') } },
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

  it('do not hide the rules when the chats are not told', async () => {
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

describe('the conditions of the rules', () => {
  it('are checked once, whatever is opened after', async () => {
    const portal = createReportPortal({
      rules: [1, 2].map((id) =>
        makeRule({ id, ruleName: `Rule ${id}`, details: { condition: `{number} > ${id} broken` } })
      ),
    });
    await openSettings(portal);
    expect(await screen.findAllByText(/^The condition is not understood/)).toHaveLength(2);
    const countChecks = () =>
      portal.getSent('put', 'previewMessage').filter(({ launchId }) => launchId === undefined);
    expect(countChecks()).toHaveLength(2);
    await userEvent.click(getButton('Add a rule'));
    await findField('Name');
    await userEvent.click(getButton('Back to the rules'));
    expect(await screen.findAllByText(/^The condition is not understood/)).toHaveLength(2);
    expect(countChecks()).toHaveLength(2);
  });
});

describe('a condition that could not be checked', () => {
  it('is checked again when the rules are read again', async () => {
    const portal = createReportPortal({
      rules: [makeRule({ details: { condition: '{number} > broken' } })],
    });
    portal.control.fails = ({ url }) => (url.endsWith('previewMessage') ? 'No answer' : '');
    await openSettings(portal);
    await waitFor(() => expect(portal.getSent('put', 'previewMessage')).not.toHaveLength(0));
    expect(screen.queryByText(/^The condition is not understood/)).toBeNull();
    portal.control.fails = () => '';
    await waitFor(() => expect(getRuleSwitch().getAttribute('aria-disabled')).toBe('false'));
    await userEvent.click(getRuleSwitch());
    expect(await screen.findByText(/^The condition is not understood/)).toBeTruthy();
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

describe('a rule that does the same as another', () => {
  it('is not saved until something in it is changed', async () => {
    const portal = createReportPortal();
    await openSettings(portal);
    await userEvent.click(getButton('Copy'));
    await userEvent.click(await screen.findByRole('button', { name: 'Create' }));
    expect(await screen.findByText(/^The rule “Nightly” sends the same to this chat/)).toBeTruthy();
    expect(portal.getSent('post', RULES)).toEqual([]);
    await userEvent.type(getField('Chat'), '2');
    await userEvent.click(getButton('Create'));
    await waitFor(() => expect(portal.getSent('post', RULES)).toHaveLength(1));
  });

  it('is found among encrypted rules', async () => {
    const details = { apiKey: hide('1:token'), chatId: hide('-1001') };
    const portal = createReportPortal({ rules: [makeRule({ details })] });
    await openSettings(portal);
    await userEvent.click(getButton('Copy'));
    await userEvent.click(await screen.findByRole('button', { name: 'Create' }));
    expect(await screen.findByText(/^The rule “Nightly” sends the same to this chat/)).toBeTruthy();
  });

  it('is not made by an edit either', async () => {
    const portal = createReportPortal({
      rules: [makeRule(), makeRule({ id: 2, ruleName: 'Other', details: { chatId: '-100' } })],
    });
    await openRule(portal);
    fireEvent.change(getField('Chat'), { target: { value: '-100' } });
    await userEvent.click(getButton('Save'));
    expect(await screen.findByText(/^The rule “Other” sends the same to this chat/)).toBeTruthy();
    expect(portal.getSent('put', RULES)).toEqual([]);
  });

  it('can be edited when there were two of them before', async () => {
    const portal = createReportPortal({
      rules: [makeRule(), makeRule({ id: 2, ruleName: 'Same', details: { apiKey: '2:other' } })],
    });
    await openRule(portal);
    await userEvent.type(getField('Bot token'), '3:new');
    expect((await saveRule(portal)).ruleDetails.apiKey).toBe(hide('1:token3:new'));
  });
});

describe('the list of rules', () => {
  it('closes the form of a saved rule when only the list fails after it (8)', async () => {
    const portal = createReportPortal();
    await openSettings(portal);
    await userEvent.click(getButton('Add a rule'));
    await userEvent.type(getField('Name'), 'Fresh');
    await userEvent.type(getField('Chat'), '-1002');
    portal.control.fails = ({ method, url }) =>
      method === 'get' && url.endsWith(RULES) ? 'The server is busy' : '';
    await userEvent.click(getButton('Create'));
    expect(await screen.findByText(/The rule is saved, but .*The server is busy/)).toBeTruthy();
    expect(screen.queryByRole('button', { name: 'Create' })).toBeNull();
    expect(portal.getSent('post', RULES)).toHaveLength(1);
  });

  it('keeps the form with the reason when the rule is not saved (8)', async () => {
    const portal = createReportPortal();
    await openSettings(portal);
    await userEvent.click(getButton('Edit'));
    await userEvent.type(getField('Name'), ' 2');
    portal.control.fails = ({ method }) => (method === 'put' ? 'Refused' : '');
    await userEvent.click(getButton('Save'));
    expect(await screen.findByText('Refused')).toBeTruthy();
    expect(getField('Name').value).toBe('Nightly 2');
  });

  it('is opened with rules of any shape (7)', async () => {
    const texts = { chatId: 5, apiKey: 12, messageTemplate: 7, condition: 1 };
    const ruleDetails = { ...texts, automatic: 'true' };
    const portal = createReportPortal({
      rules: [{ ...makeRule(), ruleDetails: { ...ruleDetails, comparedBy: 'platform' } } as any],
    });
    await openSettings(portal);
    await userEvent.click(getButton('Edit'));
    expect(getField('Message template').value).toBe('7');
    expect(getField('Condition').value).toBe('1');
  });

  it('does not show the rules of the project that was left (16)', async () => {
    const portal = createReportPortal();
    portal.control.holds = ({ url }) => url.includes('/demo/') && url.endsWith(RULES);
    const { rerender } = render(drawSettings(portal));
    await waitFor(() => expect(portal.held).toHaveLength(1));
    portal.state.project = 'other';
    portal.state.rules = [makeRule({ ruleName: 'Of the other' })];
    rerender(drawSettings(portal));
    expect(await screen.findByText('Of the other')).toBeTruthy();
    await act(async () => portal.release());
    expect(screen.queryByText('Nightly')).toBeNull();
  });

  it('only shows the rules to those who may not change them', async () => {
    render(drawSettings(createReportPortal({ role: 'MEMBER' })));
    expect(await screen.findByText('Nightly')).toBeTruthy();
    expect(screen.queryAllByRole('button')).toEqual([]);
    expect(getRuleSwitch().disabled).toBe(true);
    expect(screen.getByText(/can also be sent by hand from the list of launches\.$/)).toBeTruthy();
  });
});
