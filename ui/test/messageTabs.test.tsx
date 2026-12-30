import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';

import { getButton, getField, openRule, openTab, saveRule, setText } from './renderSettings';
import { createReportPortal, makeLaunch, makeRule } from './reportPortal';

const SEND = 'Send to the chat of the rule';
const PASSED = 'Template for passed launches';
const FAILED_36 = makeLaunch(36, { status: 'FAILED' });
const PASSED_35 = makeLaunch(35, { status: 'PASSED' });

const getChosenTab = () => screen.getByRole('tab', { selected: true }).textContent;
const getLaunch = () => getField('Preview for the launch').value;

describe('the tabs of the messages', () => {
  it('show one text at a time, and the arrow keys go through them', async () => {
    await openRule(createReportPortal());
    const [message, passed, triage] = within(screen.getByRole('tablist')).getAllByRole('tab');
    expect(screen.getAllByRole('tabpanel')).toHaveLength(1);
    expect(message.getAttribute('aria-selected')).toBe('true');
    message.focus();
    await userEvent.keyboard('{ArrowRight}');
    expect(document.activeElement).toBe(passed);
    expect(passed.getAttribute('aria-selected')).toBe('true');
    expect(screen.getByRole('tabpanel').getAttribute('aria-labelledby')).toBe(passed.id);
    await userEvent.keyboard('{ArrowLeft}{ArrowLeft}');
    expect(document.activeElement).toBe(triage);
    expect(message.tabIndex).toBe(-1);
  });

  it('say which of them the rule has', async () => {
    const details = { passedTemplate: 'Fine', triage: true };
    await openRule(createReportPortal({ rules: [makeRule({ details })] }));
    expect(screen.getAllByRole('tab').map(({ textContent }) => textContent)).toEqual([
      'Messageexcept passed',
      'Passed launchown text',
      'Triage and replyon',
    ]);
  });
});

describe('the message about a passed launch', () => {
  it('is the same as the others at first, and gets a text of its own by one click', async () => {
    const portal = createReportPortal({ launches: [FAILED_36, PASSED_35] });
    await openRule(portal);
    expect(getLaunch()).toBe('36');
    const choice = getField('Preview for the launch') as unknown as HTMLSelectElement;
    expect(Array.from(choice.options, ({ text }) => text)).toEqual([
      'Desktop Tests #36 · failed',
      'Desktop Tests #35 · passed',
    ]);
    await openTab('Passed launch');
    expect(getLaunch()).toBe('35');
    expect(getButton('Same as “Message”').getAttribute('aria-pressed')).toBe('true');
    expect(await screen.findByText('Hello / launch 35')).toBeTruthy();
    await userEvent.click(getButton('Короткое'));
    expect(await screen.findByText(/Прошло \{statistics.* \/ launch 35$/s)).toBeTruthy();
    const { ruleDetails } = await saveRule(portal);
    expect(ruleDetails.passedTemplate).toContain('\nПрошло ');
    expect(ruleDetails.messageTemplate).toBe('Hello');
  });

  it('leaves no trace in the rule when the text is taken back', async () => {
    const portal = createReportPortal({
      rules: [makeRule({ details: { passedTemplate: 'Fine' } })],
    });
    await openRule(portal);
    await openTab('Passed launch');
    await userEvent.click(getButton('Same as “Message”'));
    expect((await saveRule(portal)).ruleDetails).not.toHaveProperty('passedTemplate');
  });

  it('is sent as it is shown, without a text to copy', async () => {
    const details = { passedTemplate: 'Fine', triage: true, triageText: '/check' };
    const portal = createReportPortal({
      rules: [makeRule({ details })],
      launches: [FAILED_36, PASSED_35],
    });
    await openRule(portal);
    await openTab('Passed launch');
    setText(PASSED, 'Very fine');
    expect(await screen.findByText('Very fine / launch 35')).toBeTruthy();
    expect(screen.queryByText('/check', { selector: 'code' })).toBeNull();
    await waitFor(() => expect(getButton(SEND).disabled).toBe(false));
    await userEvent.click(getButton(SEND));
    const [{ draft }] = portal.getSent('put', 'sendReport');
    expect(draft.ruleDetails).not.toHaveProperty('triage');
    expect(portal.getSent('put', 'sendReport')).toMatchObject([
      { launchId: '35', draft: { ruleDetails: { messageTemplate: 'Very fine' } } },
    ]);
  });

  it('is shown for another launch when none has passed, and is sent as it is shown', async () => {
    const portal = createReportPortal({
      rules: [makeRule({ details: { passedTemplate: 'Fine' } })],
      launches: [FAILED_36],
    });
    await openRule(portal);
    await openTab('Passed launch');
    expect(await screen.findByText('Fine / launch 36')).toBeTruthy();
    expect(screen.getByText(/^No passed launch is loaded/)).toBeTruthy();
    await userEvent.click(getButton(SEND));
    expect(portal.getSent('put', 'sendReport')).toMatchObject([
      { launchId: '36', draft: { ruleDetails: { messageTemplate: 'Fine' } } },
    ]);
  });

  it('is said to be sent only by hand when the choice leaves passed launches out', async () => {
    await openRule(createReportPortal());
    await openTab('Passed launch');
    const note = /waits for failures/;
    expect(screen.queryByText(note)).toBeNull();
    await userEvent.selectOptions(getField('When to send'), 'failed');
    expect(screen.getByText(note)).toBeTruthy();
    await userEvent.selectOptions(getField('When to send'), 'There are failed tests');
    expect(screen.getByText(note)).toBeTruthy();
    /** Nothing is known of a condition that the user writes. */
    await userEvent.selectOptions(getField('When to send'), 'By a condition of my own');
    setText('Condition', '1 > 0');
    expect(screen.queryByText(note)).toBeNull();
    await userEvent.selectOptions(getField('When to send'), 'failed');
    fireEvent.click(getField('Auto-report'));
    expect(screen.queryByText(note)).toBeNull();
  });
});

describe('the arrow keys with a modifier', () => {
  it('are left to the browser', async () => {
    await openRule(createReportPortal());
    const tab = screen.getByRole('tab', { name: 'Message' });
    expect(fireEvent.keyDown(tab, { key: 'ArrowRight', altKey: true })).toBe(true);
    expect(getChosenTab()).toBe('Message');
  });
});

describe('a launch of the preview', () => {
  it('comes back with its tab, and is not taken away when the user has chosen it', async () => {
    const launches = [FAILED_36, PASSED_35, makeLaunch(34, { status: 'FAILED' })];
    const portal = createReportPortal({ launches });
    await openRule(portal);
    await userEvent.selectOptions(getField('Preview for the launch'), '34');
    await openTab('Passed launch');
    expect(getLaunch()).toBe('35');
    await openTab('Message');
    expect(getLaunch()).toBe('34');
    await openTab('Triage and reply');
    await userEvent.selectOptions(getField('Preview for the launch'), '35');
    expect(getChosenTab()).toMatch(/^Triage/);
    await userEvent.type(getField('Launches'), 'Desktop Tests{Enter}');
    await waitFor(() =>
      expect(portal.requests.filter(({ url }) => /launch\?/.test(url))).toHaveLength(2)
    );
    await waitFor(() => expect(getLaunch()).toBe('35'));
  });

  it('is not one that the rule does not fit while another fits', async () => {
    const attributes = [{ key: 'os', value: 'a,b' }];
    const fitting = makeLaunch(35, { status: 'PASSED', attributes });
    const rule = makeRule({ attributes, details: { passedTemplate: 'Fine' } });
    await openRule(createReportPortal({ rules: [rule], launches: [FAILED_36, fitting] }));
    expect(getLaunch()).toBe('35');
    expect(screen.getByText(/^All the loaded launches have passed/)).toBeTruthy();
  });

  const rules = [makeRule({ details: { passedTemplate: 'Fine' } })];

  it('opens the tab of its message', async () => {
    await openRule(createReportPortal({ rules, launches: [FAILED_36, PASSED_35] }));
    await userEvent.selectOptions(getField('Preview for the launch'), '35');
    expect(getChosenTab()).toMatch(/^Passed launch/);
    expect(await screen.findByText('Fine / launch 35')).toBeTruthy();
    await userEvent.selectOptions(getField('Preview for the launch'), '36');
    expect(getChosenTab()).toMatch(/^Message/);
    expect(await screen.findByText('Hello / launch 36')).toBeTruthy();
  });

  it('is one with the message of the open tab from the start', async () => {
    const launches = [makeLaunch(37, { status: 'PASSED' }), FAILED_36];
    await openRule(createReportPortal({ rules, launches }));
    expect(getLaunch()).toBe('36');
    expect(getChosenTab()).toMatch(/^Message/);
  });

  it('may have passed when the rule has one message for all', async () => {
    await openRule(
      createReportPortal({ launches: [PASSED_35, makeLaunch(34, { status: 'FAILED' })] })
    );
    expect(getLaunch()).toBe('35');
    expect(getButton(SEND)).toBeTruthy();
    await openTab('Triage and reply');
    expect(getLaunch()).toBe('34');
  });

  it('is shown with a word about it when all have passed', async () => {
    await openRule(createReportPortal({ rules, launches: [PASSED_35] }));
    expect(screen.getByText(/^All the loaded launches have passed/)).toBeTruthy();
    expect(screen.queryByText('The reply after the triage')).toBeNull();
    await openTab('Triage and reply');
    expect(await screen.findByText('Fine / launch 35')).toBeTruthy();
    expect(getButton(SEND)).toBeTruthy();
  });
});
