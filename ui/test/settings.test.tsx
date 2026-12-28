import { act, render, screen, waitFor } from '@testing-library/react';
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
import { createReportPortal, makeRule } from './reportPortal';

const SWITCH = 'Send messages about launches to Telegram';
const RULES = 'settings/notification';

const getRuleSwitch = () => screen.getByRole<HTMLInputElement>('checkbox', { name: /is active/ });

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
    const changed = makeRule({ ruleName: 'Renamed', details: { messageTemplate: 'New text' } });
    portal.state.rules = [changed];
    await userEvent.click(getRuleSwitch());
    await screen.findByText('Renamed');
    expect(portal.getSent('put', RULES)).toEqual([{ ...changed, enabled: false }]);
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
    const ruleDetails = { chatId: 5, apiKey: 12, messageTemplate: 7, condition: 1 };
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
  });
});
