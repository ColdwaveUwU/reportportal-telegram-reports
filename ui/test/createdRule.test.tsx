import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';

import { findField, getButton, getField, openSettings, RULES, setText } from './renderSettings';
import { createReportPortal, makeLaunch, makeRule } from './reportPortal';

type Options = Parameters<typeof createReportPortal>[0];

const createRule = async (options: Options = {}) => {
  const portal = createReportPortal(options);
  await openSettings(portal);
  await userEvent.click(getButton('Add a rule'));
  await findField('Name');
  setText('Name', 'New');
  setText('Chat', '-1005');
  setText('Bot token', '5:new');
  await userEvent.click(getButton('Create'));
  await screen.findByText('The rule is saved');
  return portal;
};

describe('a rule that has just been created', () => {
  it('stays open, can send at once and says that it sends nothing by itself', async () => {
    const portal = await createRule();
    expect(getField('Name').value).toBe('New');
    expect(getField('Bot token').value).toBe('');
    expect(screen.getByText(/tick Auto-report/)).toBeTruthy();
    await userEvent.click(getField('Auto-report'));
    expect(screen.queryByText(/tick Auto-report/)).toBeNull();
    await userEvent.click(getField('Auto-report'));
    const send = await screen.findByRole<HTMLButtonElement>('button', {
      name: 'Send to the chat of the rule',
    });
    await waitFor(() => expect(send.disabled).toBe(false));
    await userEvent.click(send);
    expect(await screen.findByText(/^Sent to the chat/)).toBeTruthy();
    expect(portal.getSent('post', RULES)).toHaveLength(1);
  });

  it('hides the next token, even when the saved one was shown', async () => {
    await openSettings(createReportPortal());
    await userEvent.click(getButton('Add a rule'));
    await findField('Name');
    setText('Name', 'New');
    setText('Chat', '-1005');
    setText('Bot token', '5:new');
    await userEvent.click(getButton('Show'));
    expect(getField('Bot token').type).toBe('text');
    await userEvent.click(getButton('Create'));
    await screen.findByText('The rule is saved');
    setText('Bot token', '6:next');
    expect(getField('Bot token').type).toBe('password');
    expect(getButton('Show')).toBeTruthy();
  });

  it('is changed by the next save, not created again', async () => {
    const portal = await createRule();
    await userEvent.click(getField('Auto-report'));
    await userEvent.click(getButton('Save'));
    await screen.findByRole('button', { name: 'Add a rule' });
    expect(portal.getSent('post', RULES)).toHaveLength(1);
    const [changed] = portal.getSent('put', RULES);
    expect(changed.id).toBeTruthy();
    expect(changed.ruleDetails.automatic).toBe(true);
  });

  it('is not saved over what a colleague has changed meanwhile', async () => {
    const portal = await createRule();
    const created = portal.state.rules.find(({ ruleName }) => ruleName === 'New');
    portal.state.rules = portal.state.rules.map((rule) =>
      rule === created ? { ...rule, launchNames: ['Of a colleague'] } : rule
    );
    setText('Name', 'Newer');
    await userEvent.click(getButton('Save'));
    expect(await screen.findByText(/The rule has changed since you opened it/)).toBeTruthy();
    expect(portal.getSent('put', RULES)).toHaveLength(0);
  });

  it('goes on with the launch that the user has chosen', async () => {
    const portal = createReportPortal({ launches: [makeLaunch(35), makeLaunch(34)] });
    await openSettings(portal);
    await userEvent.click(getButton('Add a rule'));
    await findField('Name');
    await waitFor(() => expect(getField('Preview for the launch').value).toBe('35'));
    await userEvent.selectOptions(getField('Preview for the launch'), '34');
    setText('Name', 'New');
    setText('Chat', '-1005');
    await userEvent.click(getButton('Create'));
    const note = (await screen.findByText('The rule is saved')).parentElement as HTMLElement;
    expect(getField('Preview for the launch').value).toBe('34');
    const title = screen.getByRole('heading', { name: 'New' });
    expect(document.activeElement).toBe(title);
    expect(title.getAttribute('aria-describedby')).toBe(note.id);
  });

  it('need not be checked again when it has been tried before it was created', async () => {
    await openSettings(createReportPortal({ rules: [] }));
    await userEvent.click(getButton('Add a rule'));
    await screen.findByText(/characters$/);
    setText('Name', 'New');
    setText('Chat', '-1005');
    setText('Bot token', '5:new');
    await userEvent.click(getButton('Send to the chat of the rule'));
    await screen.findByText('Sent to the chat as a test.');
    await userEvent.click(getButton('Create'));
    await screen.findByText('The rule is saved');
    expect(
      await screen.findByText('The chat and the bot work: a message is sent, look at the chat.')
    ).toBeTruthy();
    await userEvent.click(getField('Auto-report'));
    expect(
      screen.getByText('The chat and the bot work: a message is sent, look at the chat.')
    ).toBeTruthy();
    setText('Chat', '-1006');
    expect(
      screen.queryByText('The chat and the bot work: a message is sent, look at the chat.')
    ).toBeNull();
  });

  it('is not said to be created when it is opened again', async () => {
    await createRule();
    await userEvent.click(getButton('Back to the rules'));
    await userEvent.click((await screen.findAllByRole('button', { name: 'Edit' }))[1]);
    await findField('Name');
    expect(screen.queryByText('The rule is saved')).toBeNull();
  });

  it('does not lead to a button that is not there when the launches are not loaded', async () => {
    const portal = createReportPortal();
    portal.control.fails = ({ url }) => (/launch\?/.test(url) ? 'Busy' : '');
    await openSettings(portal);
    await userEvent.click(getButton('Add a rule'));
    await findField('Name');
    setText('Name', 'New');
    setText('Chat', '-1005');
    await userEvent.click(getButton('Create'));
    expect(await screen.findByText('Check the chat and the bot: send a message.')).toBeTruthy();
  });

  it('has nothing to send in a project without launches, and says so', async () => {
    await createRule({ launches: [] });
    expect(await screen.findByText(/There is no finished launch/)).toBeTruthy();
    expect(screen.queryByRole('button', { name: 'Send to the chat of the rule' })).toBeNull();
  });
});

describe('the button that sends a message', () => {
  it('stands above the message, and so does what comes of it', async () => {
    const portal = createReportPortal({ rules: [makeRule()], launches: [makeLaunch(1)] });
    await openSettings(portal);
    await userEvent.click(getButton('Edit'));
    const count = await screen.findByText(/characters$/);
    const send = getButton('Send to the chat of the rule');
    const isBefore = (one: Element, other: Element) =>
      Boolean(one.compareDocumentPosition(other) & Node.DOCUMENT_POSITION_FOLLOWING); // eslint-disable-line no-bitwise -- the way of the DOM
    expect(isBefore(send, count)).toBe(true);
    await userEvent.click(send);
    expect(isBefore(await screen.findByText(/^Sent to the chat/), count)).toBe(true);
  });
});
