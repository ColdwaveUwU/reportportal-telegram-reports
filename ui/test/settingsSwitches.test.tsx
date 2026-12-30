import { cleanup, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';

import {
  drawSettings,
  findField,
  getAutoReport,
  getButton,
  getField,
  getRuleSwitch,
  openSettings,
  RULES,
  SWITCH,
} from './renderSettings';
import { createReportPortal, encrypt, makeRule, Request } from './reportPortal';

describe('the switch of Telegram', () => {
  it('asks before it switches on the notifications of the whole project', async () => {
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

  it('changes only its own attribute when the others are on', async () => {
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
    expect(portal.dispatched).toEqual([
      {
        type: 'updateConfigurationAttributes',
        payload: { 'notifications.telegram.enabled': 'false' },
      },
    ]);
  });
});

describe('the switch of a rule', () => {
  it('lets nobody open the rule with the old switch while it works', async () => {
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

  it('keeps what a colleague has changed since the tab was opened', async () => {
    const portal = createReportPortal();
    await openSettings(portal);
    const changed = makeRule({
      ruleName: 'Renamed',
      details: {
        messageTemplate: 'New text',
        apiKey: encrypt('1:token'),
        chatId: encrypt('-1001'),
      },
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
      details: { apiKey: encrypt('1:token'), chatId: encrypt('-1001'), condition: '{number} > 1' },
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
    /**
     * A browser would remove the focus from a disabled element. jsdom does not, so the attribute is
     * checked.
     */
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
    /** A colleague saved this after the list was loaded. */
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
    await userEvent.click(await screen.findByRole('button', { name: 'Back to the rules' }));
    await userEvent.click(await screen.findByRole('button', { name: 'Add a rule' }));
    await userEvent.type(await findField('Name'), 'Fresh');
    await userEvent.type(getField('Chat'), '-1002');
    expect(getField('Auto-report').checked).toBe(false);
    await userEvent.click(getField('Auto-report'));
    await userEvent.click(getButton('Create'));
    await userEvent.click(await screen.findByRole('button', { name: 'Back to the rules' }));
    await screen.findByText('Fresh');
    expect(['Nightly', 'Nightly copy', 'Fresh'].map((name) => getAutoReport(name).checked)).toEqual(
      [true, false, true]
    );
  });
});

describe('the list of rules', () => {
  it('names both checkboxes of a rule', async () => {
    await openSettings(createReportPortal());
    expect(screen.getByText('Active')).toBeTruthy();
    expect(screen.getByText('Auto-report')).toBeTruthy();
  });
});

describe('while something is being done', () => {
  const OFF = { 'notifications.enabled': 'false' };
  const isWriting = ({ method }: Request) => method === 'put' || method === 'delete';

  it('nothing else is started', async () => {
    const portal = createReportPortal({ switches: OFF });
    await openSettings(portal);
    await userEvent.click(getField(SWITCH));
    portal.control.holds = isWriting;
    await userEvent.click(getRuleSwitch());
    await waitFor(() => expect(portal.held).toHaveLength(1));
    expect(getButton('Switch all on').disabled).toBe(true);
    await userEvent.click(getButton('Switch all on'));
    await userEvent.click(getRuleSwitch());
    await userEvent.click(getAutoReport());
    expect(portal.requests.filter(isWriting)).toHaveLength(1);
    portal.control.holds = () => false;
    portal.release();
    await waitFor(() => expect(getButton('Switch all on').disabled).toBe(false));
    await userEvent.click(getButton('Switch all on'));
    expect(portal.getSent('put', 'project')).toHaveLength(1);
    expect(screen.queryByRole('button', { name: 'Switch all on' })).toBeNull();
  });

  it('the switch of the project waits too', async () => {
    const portal = createReportPortal();
    await openSettings(portal);
    portal.control.holds = isWriting;
    await userEvent.click(getRuleSwitch());
    await waitFor(() => expect(portal.held).toHaveLength(1));
    await userEvent.click(getField(SWITCH));
    expect(portal.getSent('put', 'project')).toEqual([]);
    portal.release();
  });

  it('a deletion cannot be asked for twice', async () => {
    const portal = createReportPortal();
    await openSettings(portal);
    await userEvent.click(getButton('Delete'));
    portal.control.holds = isWriting;
    await userEvent.click(getButton('Delete'));
    expect(getButton('Delete').disabled).toBe(true);
    portal.release();
  });

  it('no rule is added before the rules are read', async () => {
    const portal = createReportPortal();
    portal.control.holds = ({ method }) => method === 'get';
    render(drawSettings(portal));
    await waitFor(() => expect(portal.held).not.toHaveLength(0));
    expect(screen.queryByRole('button', { name: 'Add a rule' })).toBeNull();
    portal.release();
    expect(await screen.findByRole('button', { name: 'Add a rule' })).toBeTruthy();
  });
});
