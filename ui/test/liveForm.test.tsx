import { act, fireEvent, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';

import { CONDITIONS } from '../src/components/rules/sendCase';
import { MISTAKE_DELAY } from '../src/components/settings/form/useRuleForm';
import {
  findField,
  getButton,
  getField,
  openRule,
  openSettings,
  openTab,
  setText,
  waitOut,
} from './renderSettings';
import { createReportPortal, makeLaunch, makeRule } from './reportPortal';

const SEND = 'Send to the chat of the rule';
const MEETS = 'The launch in the preview meets this condition.';
const WRONG_CHAT = /^This is not a chat/;

const openNew = async () => {
  await openSettings(createReportPortal({ rules: [] }));
  await userEvent.click(getButton('Add a rule'));
  await findField('Name');
};

describe('a mistake in a field', () => {
  afterEach(() => {
    vi.useRealTimers();
  });

  it('is told once the user stops typing, and goes away with the next letter', async () => {
    await openNew();
    /** The middle of the pause is checked too, and on a busy computer the real clock may miss it. */
    vi.useFakeTimers();
    const pass = (time: number) => act(() => vi.advanceTimersByTime(time));
    setText('Chat', 'My team');
    expect(screen.queryByText(WRONG_CHAT)).toBeNull();
    pass(MISTAKE_DELAY - 1);
    expect(screen.queryByText(WRONG_CHAT)).toBeNull();
    pass(1);
    expect(screen.getByText(WRONG_CHAT)).toBeTruthy();
    expect(screen.queryByText(/^To My team/)).toBeNull();
    expect(getField('Chat').getAttribute('aria-invalid')).toBe('true');
    setText('Chat', '@');
    expect(screen.queryByText(WRONG_CHAT)).toBeNull();
    setText('Chat', '@team');
    pass(MISTAKE_DELAY);
    expect(screen.queryByText(WRONG_CHAT)).toBeNull();
  });

  it('waits again when the user types on, even if the old text is back', async () => {
    await openNew();
    vi.useFakeTimers();
    const pass = (time: number) => act(() => vi.advanceTimersByTime(time));
    setText('Chat', 'My team');
    pass(MISTAKE_DELAY - 1);
    setText('Chat', 'My team!');
    setText('Chat', 'My team');
    pass(MISTAKE_DELAY - 1);
    expect(screen.queryByText(WRONG_CHAT)).toBeNull();
    pass(1);
    expect(screen.getByText(WRONG_CHAT)).toBeTruthy();
    setText('Chat', '@');
    setText('Chat', 'My team');
    expect(screen.queryByText(WRONG_CHAT)).toBeNull();
  });

  it('is not told in an empty field before the first attempt to save', async () => {
    await openNew();
    setText('Name', 'x');
    setText('Name', '');
    await waitOut(MISTAKE_DELAY);
    expect(screen.queryByText('Name the rule')).toBeNull();
    await userEvent.click(getButton('Create'));
    expect(screen.getByText('Name the rule')).toBeTruthy();
  });

  it('stays while the user types in another field', async () => {
    await openNew();
    setText('Bot token', 'abc');
    await waitOut(MISTAKE_DELAY);
    setText('Name', 'Nightly');
    expect(screen.getByText(/^This is not a whole token/)).toBeTruthy();
  });
});

describe('the line before the button', () => {
  it('asks to correct a mistake before it tells what the rule does', async () => {
    await openRule(createReportPortal());
    expect(screen.getByText('To -1001: All launches · Always')).toBeTruthy();
    setText('Chat', 'team');
    await waitOut(MISTAKE_DELAY);
    expect(screen.getByText('To correct:').textContent).toBe('To correct: Chat');
  });

  it('does not call an empty message a mistake', async () => {
    const portal = createReportPortal();
    portal.state.preview = { message: '', length: 0, problems: ['the message is empty'] };
    await openRule(portal);
    expect(await screen.findByText('Cannot be sent: the message is empty')).toBeTruthy();
    expect(screen.getByText('To -1001: All launches · Always')).toBeTruthy();
    const others = ['the message is empty', 'there is no time zone "MSK"'];
    portal.state.preview = { message: '', length: 0, problems: others };
    await openTab('Message');
    setText('Message template', 'x');
    expect(
      await screen.findByText('The message has a mistake: there is no time zone "MSK"')
    ).toBeTruthy();
  });

  it('names the mistake of the message on whatever tab', async () => {
    const portal = createReportPortal();
    portal.state.preview = { problems: ['<b> is not closed'] };
    await openRule(portal);
    expect(await screen.findByText('The message has a mistake: <b> is not closed')).toBeTruthy();
    expect(getButton('Save').disabled).toBe(false);
    portal.state.preview = {};
    await openTab('Message');
    setText('Message template', 'Fine');
    expect(await screen.findByText('To -1001: All launches · Always')).toBeTruthy();
  });

  it('asks so for a condition that is not understood, while the rule reports by itself', async () => {
    const rules = [makeRule({ details: { condition: 'broken' } })];
    await openRule(createReportPortal({ rules }));
    expect((await screen.findByText('To correct:')).textContent).toBe('To correct: Condition');
    await userEvent.click(getField('Auto-report'));
    expect(screen.getByText('To -1001: All launches · Only by hand')).toBeTruthy();
  });

  it('names what is left to fill in and leads there, then tells what the rule does', async () => {
    await openNew();
    expect(screen.getByText(/^Left to fill in/).textContent).toBe(
      'Left to fill in: Name, Chat, Bot token'
    );
    ['Name', 'Chat', 'Bot token'].forEach((label) => {
      fireEvent.click(getButton(label));
      expect(document.activeElement).toBe(getField(label));
    });
    setText('Chat', '-1005');
    expect(screen.getByText(/^Left to fill in/).textContent).toBe(
      'Left to fill in: Name, Bot token'
    );
    setText('Name', 'Nightly');
    setText('Bot token', '1:a');
    expect(screen.getByText('To -1005: All launches · Only by hand')).toBeTruthy();
    await userEvent.click(getField('Auto-report'));
    await userEvent.selectOptions(getField('When to send'), 'There are failed tests');
    expect(screen.getByText('To -1005: All launches · There are failed tests')).toBeTruthy();
  });
});

describe('a choice of when to send', () => {
  it('says whether the launch of the preview fits it', async () => {
    const portal = createReportPortal({ rules: [makeRule()] });
    await openRule(portal);
    expect(screen.queryByText(/^The launch in the preview/)).toBeNull();
    await userEvent.selectOptions(getField('When to send'), 'failed');
    expect(await screen.findByText('The launch in the preview meets this condition.')).toBeTruthy();
    const asked = portal.getSent('put', 'previewMessage').map(({ condition }) => condition);
    expect(asked[asked.length - 1]).toBe(CONDITIONS.failed);
    await userEvent.selectOptions(getField('When to send'), 'There are failed tests');
    expect(await screen.findByText('The launch in the preview meets this condition.')).toBeTruthy();
    await userEvent.selectOptions(getField('When to send'), 'By a condition of my own');
    expect(screen.getAllByText('The launch in the preview meets this condition.')).toHaveLength(1);
  });
});

describe('the preview', () => {
  it('says that it is being prepared, and fades while a new one is on its way', async () => {
    const portal = createReportPortal({ rules: [makeRule()] });
    portal.control.holds = ({ url }) => url.endsWith('previewMessage');
    await openSettings(portal);
    await userEvent.click(getButton('Edit'));
    expect(await screen.findByText('The message is being prepared...')).toBeTruthy();
    await waitFor(() => expect(portal.held).not.toHaveLength(0));
    portal.control.holds = () => false;
    portal.release();
    await waitFor(() => expect(document.querySelector('[aria-busy="false"]')).toBeTruthy());
    setText('Message template', 'Another');
    expect(document.querySelector('[aria-busy="true"]')).toBeTruthy();
    await waitFor(() => expect(document.querySelector('[aria-busy="false"]')).toBeTruthy());
  });
});

describe('a launch that comes late', () => {
  it('is waited for: an answer without a launch is not a message', async () => {
    const portal = createReportPortal();
    portal.control.holds = ({ url }) => /launch\?/.test(url);
    await openSettings(portal);
    await userEvent.click(getButton('Edit'));
    await waitFor(() => expect(portal.getSent('put', 'previewMessage')).toHaveLength(1));
    portal.control.holds = ({ url }) => url.endsWith('previewMessage');
    await act(async () => portal.release());
    expect(await screen.findByText('The message is being prepared...')).toBeTruthy();
  });
});

describe('the steps after a rule is created', () => {
  const create = async (
    options: Parameters<typeof createReportPortal>[0] = {},
    isReported = false
  ) => {
    const portal = createReportPortal({ rules: [], ...options });
    await openSettings(portal);
    await userEvent.click(getButton('Add a rule'));
    await findField('Name');
    setText('Name', 'New');
    setText('Chat', '-1005');
    setText('Bot token', '5:new');
    if (isReported) {
      await userEvent.click(getField('Auto-report'));
    }
    await userEvent.click(getButton('Create'));
    await screen.findByText('The rule is saved');
    return portal;
  };
  const pressSend = async () => {
    const send = await screen.findByRole<HTMLButtonElement>('button', { name: SEND });
    await waitFor(() => expect(send.disabled).toBe(false));
    await userEvent.click(send);
  };
  const SENT = 'The chat and the bot work: a message is sent, look at the chat.';

  it('follow what the user does', async () => {
    await create();
    expect(screen.getByText(/^The rule sends nothing by itself yet/)).toBeTruthy();
    await pressSend();
    expect((await screen.findByText(SENT)).closest('[role=status]')).toBeTruthy();
    await userEvent.click(getField('Auto-report'));
    expect(screen.getByText(/^Auto-report is switched on but not saved yet/)).toBeTruthy();
    setText('Chat', '-1006');
    expect(screen.queryByText(SENT)).toBeNull();
    expect(screen.getByText(/^Check the chat and the bot/)).toBeTruthy();
  });

  it('give way to the reason why the next save is refused', async () => {
    const portal = await create();
    portal.control.fails = ({ method }) => (method === 'put' ? 'Refused' : '');
    setText('Name', 'Newer');
    await userEvent.click(getButton('Save'));
    expect(await screen.findByText('Refused')).toBeTruthy();
    expect(screen.queryByText('The rule is saved')).toBeNull();
  });

  it('do not take a reply for the message', async () => {
    await create();
    await openTab('Triage and reply');
    await userEvent.click(getField('Triage'));
    await userEvent.click(getButton('Save'));
    await userEvent.click((await screen.findAllByRole('button', { name: 'Copy' }))[0]);
    setText('Chat', '-1007');
    await userEvent.click(getButton('Create'));
    await screen.findByText('The rule is saved');
    await openTab('Triage and reply');
    const reply = await screen.findByRole<HTMLButtonElement>('button', { name: 'Send the reply' });
    await waitFor(() => expect(reply.disabled).toBe(false));
    await userEvent.click(reply);
    await screen.findByText(/^Sent/);
    expect(screen.queryByText(SENT)).toBeNull();
  });

  it('tell whether the saved rule reports by itself', async () => {
    await create({}, true);
    expect(screen.getByText(/^Auto-report is on: the next launches/)).toBeTruthy();
    await userEvent.click(getField('Auto-report'));
    expect(screen.getByText(/^Auto-report is switched off but not saved yet/)).toBeTruthy();
  });

  it('promise no reports while Telegram is off in the project', async () => {
    await create({ switches: { 'notifications.telegram.enabled': 'false' } }, true);
    expect(screen.getByText(/^Auto-report is on, but nothing is sent/)).toBeTruthy();
  });

  it('do not say that a message is sent when Telegram has refused it', async () => {
    const portal = await create();
    portal.control.fails = ({ url }) =>
      url.endsWith('sendReport') ? 'Not sent. chat not found' : '';
    await pressSend();
    expect(await screen.findByText(/chat not found/)).toBeTruthy();
    expect(screen.queryByText(SENT)).toBeNull();
  });
});

describe('an old answer', () => {
  it('is not told about another launch', async () => {
    const portal = createReportPortal({
      rules: [makeRule({ sendCase: 'failed' })],
      launches: [makeLaunch(35), makeLaunch(34)],
    });
    await openRule(portal);
    await screen.findByText(MEETS);
    portal.control.holds = ({ url }) => url.endsWith('previewMessage');
    await userEvent.selectOptions(getField('Preview for the launch'), '34');
    expect(screen.queryByText(MEETS)).toBeNull();
    expect(screen.getByText('It is being checked...')).toBeTruthy();
  });

  it('does not close the way to send when only the choice has changed', async () => {
    const portal = createReportPortal({ rules: [makeRule()] });
    await openRule(portal);
    const send = await screen.findByRole<HTMLButtonElement>('button', { name: SEND });
    await userEvent.click(send);
    await screen.findByText(/^Sent to the chat/);
    portal.control.holds = ({ url }) => url.endsWith('previewMessage');
    await userEvent.selectOptions(getField('When to send'), 'failed');
    expect(send.disabled).toBe(false);
    expect(screen.getByText(/^Sent to the chat/)).toBeTruthy();
  });

  it('about no condition is asked for while the rule is sent by hand', async () => {
    const rule = makeRule({ sendCase: 'failed', details: { automatic: undefined } });
    const portal = createReportPortal({ rules: [rule] });
    await openRule(portal);
    await screen.findByRole('button', { name: SEND });
    const asked = portal.getSent('put', 'previewMessage').map(({ condition }) => condition);
    expect(asked).toEqual(asked.map(() => undefined));
  });
});
