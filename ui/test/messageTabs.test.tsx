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

describe('the tabs of the form', () => {
  it('open the bot and the chat first, and show one part at a time', async () => {
    await openRule(createReportPortal());
    const tabs = within(screen.getByRole('tablist')).getAllByRole('tab');
    expect(tabs.map(({ textContent }) => textContent?.trim())).toEqual([
      'Bot and chat',
      'Sending by itself',
      'Message',
      'Passed launch',
      'Triage and reply',
      'More',
    ]);
    const [main, sending] = tabs;
    expect(screen.getAllByRole('tabpanel')).toHaveLength(1);
    expect(screen.getByRole('tabpanel').contains(getField('Chat'))).toBe(true);
    expect(main.getAttribute('aria-selected')).toBe('true');
    /** They are of use on every tab. */
    await openTab('More');
    expect(getButton('Save')).toBeTruthy();
    expect(getButton(SEND)).toBeTruthy();
    await openTab('Bot and chat');
    main.focus();
    await userEvent.keyboard('{ArrowRight}');
    expect(document.activeElement).toBe(sending);
    expect(screen.getByRole('tabpanel').getAttribute('aria-labelledby')).toBe(sending.id);
    await userEvent.keyboard('{ArrowLeft}{ArrowLeft}');
    expect(getChosenTab()).toBe('More');
    expect(main.tabIndex).toBe(-1);
  });

  it('say what the rule has', async () => {
    const details = { passedTemplate: 'Fine', triage: true, automatic: undefined };
    await openRule(createReportPortal({ rules: [makeRule({ details })] }));
    const tabs = screen.getAllByRole('tab').map(({ textContent }) => textContent);
    expect(tabs.slice(1, 5)).toEqual([
      'Sending by hand',
      'Message except passed',
      'Passed launch own text',
      'Triage and reply on',
    ]);
  });

  it('say that nothing is sent by itself now', async () => {
    await openRule(createReportPortal({ rules: [makeRule({ enabled: false })] }));
    expect(screen.getByRole('tab', { name: 'Sending off now' })).toBeTruthy();
  });

  it('say so when Telegram is off in the project', async () => {
    await openRule(createReportPortal({ switches: { 'notifications.telegram.enabled': 'false' } }));
    expect(screen.getByRole('tab', { name: 'Sending off now' })).toBeTruthy();
  });

  it.each([
    ['Name', '', 'Name', 'telegram-name'],
    ['Chat', 'team', 'Chat', 'telegram-chat'],
    ['Bot token', 'abc', 'Bot token', 'telegram-token'],
  ])('mark the first one for a mistake in the %s', async (field, text, label, id) => {
    await openRule(createReportPortal());
    setText(field, text);
    await userEvent.click(getButton('Save'));
    await openTab('More');
    expect(screen.getByRole('tab', { name: 'Bot and chat to correct' })).toBeTruthy();
    await userEvent.click(getButton(label));
    expect(document.activeElement?.id).toBe(id);
  });

  it('mark a condition that is not understood at once, and lead to it', async () => {
    await openRule(createReportPortal({ rules: [makeRule({ details: { condition: 'broken' } })] }));
    expect(await screen.findByRole('tab', { name: 'Sending to correct' })).toBeTruthy();
    expect(getChosenTab()).toBe('Bot and chat');
    await userEvent.click(getButton('Condition'));
    expect(document.activeElement).toBe(getField('Condition'));
    /** The focus is moved once, and then it is the user who moves it. */
    getField('Launches').focus();
    setText('Condition', 'broken too');
    expect(document.activeElement).toBe(getField('Launches'));
  });

  it('have a panel each', async () => {
    await openRule(createReportPortal());
    screen.getAllByRole('tab').forEach((tab) => {
      const panel = document.getElementById(tab.getAttribute('aria-controls') || '');
      expect(panel?.getAttribute('aria-labelledby')).toBe(tab.id);
    });
  });

  it('lead to the field to correct, wherever it is', async () => {
    await openRule(createReportPortal());
    setText('Launch attributes: key', 'os');
    await openTab('Message');
    await userEvent.click(getButton('Save'));
    expect(getChosenTab()).toBe('Sending to correct');
    expect(getButton('Launch attributes')).toBeTruthy();
    expect(document.activeElement).toBe(getField('Value'));
    setText('Launch attributes: key', '');
    setText('Chat', '');
    await userEvent.click(getButton('Chat'));
    expect(getChosenTab()).toBe('Bot and chat to correct');
    expect(document.activeElement).toBe(getField('Chat'));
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
    const tab = screen.getByRole('tab', { name: 'Bot and chat' });
    expect(fireEvent.keyDown(tab, { key: 'ArrowRight', altKey: true })).toBe(true);
    expect(getChosenTab()).toBe('Bot and chat');
  });
});

describe('a launch of the preview', () => {
  it('comes back with its tab, and is not taken away when the user has chosen it', async () => {
    const launches = [FAILED_36, PASSED_35, makeLaunch(34, { status: 'FAILED' })];
    const portal = createReportPortal({ launches });
    await openRule(portal);
    await openTab('Message');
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
    await openTab('Message');
    expect(getLaunch()).toBe('35');
    expect(screen.getByText(/^All the loaded launches have passed/)).toBeTruthy();
  });

  const rules = [makeRule({ details: { passedTemplate: 'Fine' } })];

  it('opens the tab of its message', async () => {
    await openRule(createReportPortal({ rules, launches: [FAILED_36, PASSED_35] }));
    await openTab('Message');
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
    await openTab('Message');
    expect(getLaunch()).toBe('36');
    expect(getChosenTab()).toMatch(/^Message/);
  });

  it('may have passed when the rule has one message for all', async () => {
    await openRule(
      createReportPortal({ launches: [PASSED_35, makeLaunch(34, { status: 'FAILED' })] })
    );
    await openTab('Message');
    expect(getLaunch()).toBe('35');
    expect(getButton(SEND)).toBeTruthy();
    await openTab('Triage and reply');
    expect(getLaunch()).toBe('34');
  });

  it('is shown with a word about it when all have passed', async () => {
    await openRule(createReportPortal({ rules, launches: [PASSED_35] }));
    await openTab('Message');
    expect(screen.getByText(/^All the loaded launches have passed/)).toBeTruthy();
    expect(screen.queryByText('The reply after the triage')).toBeNull();
    await openTab('Triage and reply');
    expect(await screen.findByText('Fine / launch 35')).toBeTruthy();
    expect(getButton(SEND)).toBeTruthy();
  });

  it('stays on every tab it is right for, once the user has chosen it', async () => {
    const failed = [36, 34, 33].map((id) => makeLaunch(id, { status: 'FAILED' }));
    await openRule(
      createReportPortal({ rules, launches: [failed[0], PASSED_35, failed[1], failed[2]] })
    );
    await openTab('Message');
    await userEvent.selectOptions(getField('Preview for the launch'), '34');
    await openTab('Bot and chat');
    expect(getLaunch()).toBe('34');
    await openTab('Passed launch');
    expect(getLaunch()).toBe('35');
    await openTab('Sending');
    expect(getLaunch()).toBe('34');
  });

  it('is the same on the tabs that are not about a message', async () => {
    await openRule(createReportPortal({ rules, launches: [FAILED_36, PASSED_35] }));
    await openTab('Passed launch');
    expect(getLaunch()).toBe('35');
    await openTab('Sending');
    expect(getLaunch()).toBe('36');
    await openTab('More');
    expect(getLaunch()).toBe('36');
  });

  it('may be any when none is right for the tab', async () => {
    const launches = [FAILED_36, makeLaunch(34, { status: 'FAILED' })];
    await openRule(createReportPortal({ rules, launches }));
    await openTab('Passed launch');
    await userEvent.selectOptions(getField('Preview for the launch'), '34');
    expect(getChosenTab()).toMatch(/^Passed launch/);
    expect(getLaunch()).toBe('34');
  });

  it('stays, and so does the tab, while the user is not at the messages', async () => {
    await openRule(createReportPortal({ rules, launches: [PASSED_35, FAILED_36] }));
    expect(getLaunch()).toBe('35');
    expect(await screen.findByText('Fine / launch 35')).toBeTruthy();
    await openTab('Sending');
    await userEvent.selectOptions(getField('Preview for the launch'), '36');
    expect(getChosenTab()).toMatch(/^Sending/);
    expect(await screen.findByText('Hello / launch 36')).toBeTruthy();
  });
});
