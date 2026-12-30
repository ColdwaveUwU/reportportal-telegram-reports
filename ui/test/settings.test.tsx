import { act, render, screen, waitFor } from '@testing-library/react';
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
} from './renderSettings';
import { createReportPortal, makeRule, Request } from './reportPortal';

describe('the list of rules', () => {
  it('is opened with rules of any shape', async () => {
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

  it('does not show the rules of the project that was left', async () => {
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
    expect(
      screen.getByText(/can also be sent by hand from the list of launches\. Only project managers/)
    ).toBeTruthy();
  });
});

describe('the rules that could not be read', () => {
  it('are asked for once more at a time, and not offered to be before they have failed', async () => {
    const portal = createReportPortal();
    const isReading = ({ url }: Request) => url.endsWith(RULES);
    const countReadings = () => portal.requests.filter(isReading).length;
    portal.control.holds = isReading;
    portal.control.fails = (request) => (isReading(request) ? 'Gateway timeout' : '');
    render(drawSettings(portal));
    await waitFor(() => expect(portal.held).toHaveLength(1));
    expect(screen.queryByRole('button', { name: 'Try again' })).toBeNull();
    portal.release();
    await userEvent.click(await screen.findByRole('button', { name: 'Try again' }));
    await waitFor(() => expect(countReadings()).toBe(2));
    await userEvent.click(getButton('Try again'));
    expect(countReadings()).toBe(2);
    expect(getButton('Try again').getAttribute('aria-disabled')).toBe('true');
    portal.release();
  });

  it('can be asked for again', async () => {
    const portal = createReportPortal();
    portal.control.fails = ({ url }) => (url.endsWith(RULES) ? 'Gateway timeout' : '');
    render(drawSettings(portal));
    await userEvent.click(await screen.findByRole('button', { name: 'Try again' }));
    expect((await screen.findByRole('alert')).textContent).toBe('Gateway timeout');
    portal.control.fails = () => '';
    await userEvent.click(getButton('Try again'));
    expect(await screen.findByText('Nightly')).toBeTruthy();
    expect(screen.queryByRole('button', { name: 'Try again' })).toBeNull();
    expect(screen.queryByRole('alert')).toBeNull();
    expect(document.activeElement).toBe(screen.getByRole('group', { name: 'Rules' }));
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
  it('has no warning, even if it is a word that every object has', async () => {
    const portal = createReportPortal({
      rules: [makeRule({ details: { condition: 'constructor' } })],
    });
    portal.control.fails = ({ url }) => (url.endsWith('previewMessage') ? 'No answer' : '');
    await openSettings(portal);
    expect(screen.queryByText(/^The condition is not understood/)).toBeNull();
  });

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

describe('the rights', () => {
  it.each([
    ['OPERATOR', false, false],
    ['CUSTOMER', false, false],
    ['MEMBER', false, false],
    ['PROJECT_MANAGER', false, true],
    ['OPERATOR', true, true],
  ])('of a %s (administrator: %s) let the rules be changed: %s', async (role, isAdmin, canEdit) => {
    render(drawSettings(createReportPortal({ role, isAdmin })));
    await screen.findByText('Nightly');
    await waitFor(() => expect(screen.queryAllByRole('button').length > 0).toBe(canEdit));
    screen
      .getAllByRole<HTMLInputElement>('checkbox')
      .forEach(({ disabled }) => expect(disabled).toBe(!canEdit));
  });
});

describe('the names of launches', () => {
  it('are only a help: the form is of use without them', async () => {
    const portal = createReportPortal();
    portal.control.fails = ({ url }) => (url.endsWith('launch/names') ? 'No connection' : '');
    await openRule(portal);
    expect(getField('Launches').list?.children).toHaveLength(0);
    expect(screen.queryByText('No connection')).toBeNull();
  });
});
