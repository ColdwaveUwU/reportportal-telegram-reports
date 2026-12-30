import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';

import {
  getAutoReport,
  getButton,
  getField,
  getRuleSwitch,
  openRule,
  openSettings,
  setText,
  SWITCH,
} from './renderSettings';
import { createReportPortal, makeRule } from './reportPortal';

describe('a deletion', () => {
  it('is of the right rule among those of one name, and once by two quick presses', async () => {
    const rules = [1, 2, 3].map((id) => makeRule({ id, details: { chatId: `-100${id}` } }));
    const portal = createReportPortal({ rules });
    await openSettings(portal);
    await userEvent.click(screen.getAllByRole('button', { name: 'Delete' })[1]);
    await userEvent.dblClick(screen.getAllByRole('button', { name: 'Delete' })[1]);
    await waitFor(() => expect(screen.getAllByText('Nightly')).toHaveLength(2));
    expect(portal.state.rules.map(({ id }) => id)).toEqual([1, 3]);
    expect(portal.requests.filter(({ method }) => method === 'delete')).toHaveLength(1);
  });

  it('that fails keeps the rule and tells why', async () => {
    const portal = createReportPortal();
    await openSettings(portal);
    portal.control.fails = ({ method }) => (method === 'delete' ? 'No connection' : '');
    await userEvent.click(getButton('Delete'));
    await userEvent.click(getButton('Delete'));
    expect((await screen.findByRole('alert')).textContent).toBe('No connection');
    expect(screen.getByText('Nightly')).toBeTruthy();
  });

  it('asks no more when only the list cannot be read after it', async () => {
    const portal = createReportPortal();
    await openSettings(portal);
    await userEvent.click(getButton('Delete'));
    portal.control.fails = ({ method }) => (method === 'get' ? 'No connection' : '');
    await userEvent.click(getButton('Delete'));
    expect((await screen.findByRole('alert')).textContent).toBe(
      'The rule is deleted, but the list below is not up to date: No connection'
    );
    expect(screen.queryByText('Delete the rule?')).toBeNull();
  });
});

describe('a rule deleted elsewhere', () => {
  it.each(['switch', 'auto-report', 'deletion', 'saving'])(
    'leaves the list when its %s is refused, and the reason stays',
    async (action) => {
      const portal = createReportPortal();
      await (action === 'saving' ? openRule : openSettings)(portal);
      portal.state.rules = [];
      /** ReportPortal returns an error if the rule does not exist. */
      portal.control.fails = ({ method }) => (method === 'delete' ? 'Not found' : '');
      if (action === 'deletion') {
        await userEvent.click(getButton('Delete'));
        await userEvent.click(getButton('Delete'));
      } else if (action === 'saving') {
        setText('Name', 'Other');
        await userEvent.click(getButton('Save'));
      } else {
        await userEvent.click(action === 'switch' ? getRuleSwitch() : getAutoReport());
      }
      expect((await screen.findByRole('alert')).textContent).toMatch(
        /^(Not found|The rule is no longer in the project)$/
      );
      if (action === 'saving') {
        await userEvent.click(getButton('Back to the rules'));
        await userEvent.click(getButton('Leave without saving'));
      }
      expect(await screen.findByText(/^There are no rules yet/)).toBeTruthy();
    }
  );

  it('does not close the question about another one', async () => {
    const portal = createReportPortal({
      rules: [makeRule(), makeRule({ id: 2, ruleName: 'Web' })],
    });
    await openSettings(portal);
    await userEvent.click(screen.getAllByRole('button', { name: 'Delete' })[1]);
    portal.state.rules = portal.state.rules.slice(1);
    await userEvent.click(getField('Rule Nightly is active'));
    await waitFor(() => expect(screen.queryByText('Nightly')).toBeNull());
    expect(screen.getByText('Delete the rule?')).toBeTruthy();
  });

  it('gives its focus to the list', async () => {
    const portal = createReportPortal();
    await openSettings(portal);
    portal.state.rules = [];
    portal.control.fails = ({ method }) => (method === 'delete' ? 'Not found' : '');
    portal.control.holds = ({ method }) => method === 'get';
    await userEvent.click(getButton('Delete'));
    await userEvent.click(getButton('Delete'));
    await screen.findByText('Not found');
    portal.release();
    await screen.findByText(/^There are no rules yet/);
    expect(document.activeElement).toBe(screen.getByRole('group', { name: 'Rules' }));
  });
});

describe('what the user is asked about', () => {
  it('waits while another rule is open in the form', async () => {
    const rules = [makeRule(), makeRule({ id: 2, ruleName: 'Web' })];
    const switches = { 'notifications.enabled': 'false' };
    await openSettings(createReportPortal({ rules, switches }));
    await userEvent.click(getField(SWITCH));
    await userEvent.click(screen.getAllByRole('button', { name: 'Delete' })[0]);
    await userEvent.click(getButton('Edit'));
    await userEvent.click(await screen.findByRole('button', { name: 'Back to the rules' }));
    expect(screen.getByText('Delete the rule?')).toBeTruthy();
    expect(getButton('Switch all on')).toBeTruthy();
  });
});
