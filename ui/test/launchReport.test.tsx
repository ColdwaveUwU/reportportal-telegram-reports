import { act, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';

import { LaunchReport } from '../src/components/launchReport';
import { createReportPortal, makeLaunch, makeRule } from './reportPortal';

const PROD = [{ key: 'env', value: 'prod' }];
const DEV = [{ key: 'env', value: 'dev' }];
const LAUNCH = makeLaunch(35, { attributes: DEV });
const SEND = 'Send to the chat of the rule';

const open = async (portal: ReturnType<typeof createReportPortal>, launch = LAUNCH) => {
  const { lib, selectors, actions, utils } = portal.props;
  render(
    <LaunchReport lib={lib} selectors={selectors} actions={actions} utils={utils} item={launch} />
  );
  await userEvent.click(screen.getByRole('button', { name: 'Send to Telegram' }));
  const choice = screen.getByLabelText<HTMLSelectElement>('Notification rule');
  await waitFor(() => expect(choice.options[0].textContent).not.toBe('Loading...'));
  return choice;
};

describe('the window of a launch', () => {
  it('chooses the rule that fits by the name, the attributes and the switch', async () => {
    const portal = createReportPortal({
      rules: [
        makeRule({ id: 1, ruleName: 'Prod', attributes: PROD }),
        makeRule({ id: 2, ruleName: 'Off', attributes: DEV, enabled: false }),
        makeRule({ id: 3, ruleName: 'Other name', launchNames: ['Web'] }),
        makeRule({ id: 4, ruleName: 'Dev', attributes: DEV }),
      ],
    });
    expect((await open(portal)).value).toBe('4');
  });

  it('offers rules that are sent only by hand, as all are at first', async () => {
    const portal = createReportPortal({
      rules: [makeRule({ details: { automatic: undefined } })],
    });
    expect((await open(portal)).value).toBe('1');
    await screen.findByText(/^Hello/);
    await userEvent.click(screen.getByRole('button', { name: SEND }));
    expect(portal.getSent('put', 'sendReport')).toMatchObject([{ ruleId: '1' }]);
  });

  it('has both texts of a rule with the triage, and sends the reply on its own', async () => {
    const details = { triage: true, triageText: '/check {link}', triageReply: 'Done' };
    const portal = createReportPortal({ rules: [makeRule({ details })] });
    await open(portal);
    expect((await screen.findByText('/check {link}')).tagName).toBe('CODE');
    await screen.findByText('Done / launch 35');
    await userEvent.click(screen.getByRole('button', { name: 'Send the reply' }));
    expect((await screen.findByRole('status')).textContent).toContain('Sent to the chat');
    expect(portal.getSent('put', 'sendReply')).toMatchObject([
      { ruleId: '1', launchId: '35', text: 'Done' },
    ]);
    expect(portal.getSent('put', 'sendReport')).toEqual([]);
  });

  it('shows and sends the message that a passed launch has', async () => {
    const details = { passedTemplate: 'Fine', triage: true, triageText: '/check' };
    const passed = makeLaunch(35, { status: 'PASSED', attributes: DEV });
    const portal = createReportPortal({ rules: [makeRule({ details })], launches: [passed] });
    await open(portal, passed);
    await screen.findByText('Fine / launch 35');
    expect(await screen.findByText('Default reply / launch 35')).toBeTruthy();
    await userEvent.click(screen.getByRole('button', { name: SEND }));
    /** The server chooses the message too, by the status the launch has now. */
    const [report] = portal.getSent('put', 'sendReport');
    expect(report).toMatchObject({ ruleId: '1' });
    expect(report).not.toHaveProperty('template');
  });

  it('tells what goes to Telegram besides the text, with the addresses of the buttons', async () => {
    const buttons = [
      [{ text: 'Log in', url: 'https://evil.example/' }],
      [
        { text: 'App', web_app: { url: 'https://app.example/' } },
        { text: 'Ok', callback_data: '1' },
      ],
    ];
    const telegramOptions = {
      text: 'Other',
      chat_id: '@other',
      message_thread_id: 12,
      reply_markup: { inline_keyboard: buttons },
    };
    const portal = createReportPortal({
      rules: [makeRule({ details: { telegramOptions } }), makeRule({ id: 2, ruleName: 'Plain' })],
    });
    const choice = await open(portal);
    expect((await screen.findByText(/^Also sent/)).textContent).toBe(
      'Also sent: message_thread_id:12, reply_markup: “Log in” https://evil.example/, “App” https://app.example/, “Ok”'
    );
    expect(document.querySelector('dialog a')).toBeNull();
    await userEvent.selectOptions(choice, 'Plain');
    expect(screen.queryByText(/^Also sent/)).toBeNull();
  });

  it.each([
    [{ keyboard: [['Yes']] }, '{"keyboard":[["Yes"]]}'],
    [
      { inline_keyboard: [[{ url: 'https://x/' }]] },
      '{"inline_keyboard":[[{"url":"https://x/"}]]}',
    ],
    ['{"inline_keyboard":[]}', '"{\\"inline_keyboard\\":[]}"'],
    [{ inline_keyboard: [[{ text: 'a', url: { toString: 1 } }]] }, ' “a”'],
    [{ inline_keyboard: [null] }, '{"inline_keyboard":[null]}'],
  ])('shows other markup as it is written: %j', async (markup, shown) => {
    const details = { telegramOptions: { reply_markup: markup } };
    await open(createReportPortal({ rules: [makeRule({ details })] }));
    expect((await screen.findByText(/^Also sent/)).textContent).toBe(
      `Also sent: reply_markup:${shown}`
    );
  });

  it('has no reply for a rule without the triage', async () => {
    await open(createReportPortal());
    await screen.findByText(/^Hello/);
    expect(screen.queryByText('The reply after the triage')).toBeNull();
  });

  it('chooses nothing when no rule fits, so nothing can be sent by a slip', async () => {
    const portal = createReportPortal({ rules: [makeRule({ attributes: PROD })] });
    const choice = await open(portal);
    expect(choice.value).toBe('');
    expect(choice.selectedOptions[0].textContent).toBe('Choose a rule');
    expect(screen.queryByRole('button', { name: SEND })).toBeNull();
    await userEvent.selectOptions(choice, 'Nightly');
    expect(await screen.findByRole('button', { name: SEND })).toBeTruthy();
  });

  it('does not send by another rule until its message is shown', async () => {
    const portal = createReportPortal({
      rules: [
        makeRule({ id: 1, ruleName: 'First', details: { messageTemplate: 'One' } }),
        makeRule({ id: 2, ruleName: 'Second', details: { messageTemplate: 'Two' } }),
      ],
    });
    const choice = await open(portal);
    await screen.findByText(/^One/);
    const send = screen.getByRole<HTMLButtonElement>('button', { name: SEND });
    expect(send.disabled).toBe(false);

    portal.control.holds = ({ url }) => url.endsWith('previewMessage');
    await userEvent.selectOptions(choice, 'Second');
    expect(screen.getByText(/^One/)).toBeTruthy();
    expect(send.disabled).toBe(true);
    await userEvent.click(send);
    expect(portal.getSent('put', 'sendReport')).toEqual([]);

    await waitFor(() => expect(portal.held).toHaveLength(1));
    portal.release();
    await screen.findByText(/^Two/);
    await userEvent.click(screen.getByRole('button', { name: SEND }));
    expect(portal.getSent('put', 'sendReport')).toMatchObject([{ ruleId: '2', template: 'Two' }]);
    expect((await screen.findByRole('status')).textContent).toContain('"Second"');
  });

  it.each([
    ['CUSTOMER', false, 0],
    ['OPERATOR', false, 0],
    ['MEMBER', false, 1],
    ['PROJECT_MANAGER', false, 1],
    ['CUSTOMER', true, 1],
  ])('is offered to a %s (administrator: %s) as the server allows', (role, isAdmin, count) => {
    const { lib, selectors, actions, utils } = createReportPortal({ role, isAdmin }).props;
    render(
      <LaunchReport lib={lib} selectors={selectors} actions={actions} utils={utils} item={LAUNCH} />
    );
    expect(screen.queryAllByRole('button')).toHaveLength(count);
  });

  it('is closed by the button', async () => {
    await open(createReportPortal());
    await userEvent.click(screen.getByRole('button', { name: 'Close' }));
    expect(screen.queryByRole('dialog')).toBeNull();
  });

  it('tells why there are no rules and keeps its clicks from the list of launches', async () => {
    const portal = createReportPortal();
    portal.control.fails = () => 'No connection';
    const onRow = vi.fn();
    const { lib, selectors, actions, utils } = portal.props;
    render(
      // eslint-disable-next-line jsx-a11y/click-events-have-key-events, jsx-a11y/no-static-element-interactions -- a fake row of the list of launches
      <div onClick={onRow}>
        <LaunchReport
          lib={lib}
          selectors={selectors}
          actions={actions}
          utils={utils}
          item={LAUNCH}
        />
      </div>
    );
    await userEvent.click(screen.getByRole('button', { name: 'Send to Telegram' }));
    onRow.mockClear();
    await userEvent.click(await screen.findByText('No connection'));
    expect(onRow).not.toHaveBeenCalled();
  });

  it('asks for the rules every time it is opened, and never before', async () => {
    const portal = createReportPortal();
    const { lib, selectors, actions, utils } = portal.props;
    render(
      <LaunchReport lib={lib} selectors={selectors} actions={actions} utils={utils} item={LAUNCH} />
    );
    /** Every launch in the list has this button, so it must make no requests before a click. */
    expect(portal.requests).toEqual([]);
    await userEvent.click(screen.getByRole('button', { name: 'Send to Telegram' }));
    await screen.findByRole('option', { name: 'Nightly' });
    await userEvent.click(screen.getByRole('button', { name: 'Close' }));
    portal.state.rules = [makeRule({ ruleName: 'Renamed' })];
    await userEvent.click(screen.getByRole('button', { name: 'Send to Telegram' }));
    expect(await screen.findByRole('option', { name: 'Renamed' })).toBeTruthy();
    expect(screen.queryByRole('option', { name: 'Nightly' })).toBeNull();
  });

  it('starts anew when it is opened again', async () => {
    const portal = createReportPortal();
    portal.control.fails = () => 'No connection';
    const choice = await open(portal);
    expect(await screen.findByText('No connection')).toBeTruthy();
    await userEvent.click(screen.getByRole('button', { name: 'Close' }));
    const openHeld = async () => {
      portal.control.holds = ({ url }) => url.endsWith('settings/notification');
      await userEvent.click(screen.getByRole('button', { name: 'Send to Telegram' }));
      return screen.getByLabelText<HTMLSelectElement>('Notification rule');
    };
    expect(choice.isConnected).toBe(false);
    portal.control.fails = () => '';
    expect((await openHeld()).textContent).toBe('Loading...');
    expect(screen.queryByText('No connection')).toBeNull();
    await act(async () => portal.release());
    expect(await screen.findByText(/^Hello/)).toBeTruthy();
    await userEvent.click(screen.getByRole('button', { name: 'Close' }));
    const again = await openHeld();
    expect(again.textContent).toBe('Loading...');
    expect(again.value).toBe('');
    expect(screen.queryByText(/^Hello/)).toBeNull();
    portal.release();
  });

  it('has the rules of the project that is open now', async () => {
    const portal = createReportPortal();
    const { lib, selectors, actions, utils } = portal.props;
    const draw = () => (
      <LaunchReport lib={lib} selectors={selectors} actions={actions} utils={utils} item={LAUNCH} />
    );
    const { rerender } = render(draw());
    await userEvent.click(screen.getByRole('button', { name: 'Send to Telegram' }));
    await screen.findByRole('option', { name: 'Nightly' });
    portal.state.project = 'other';
    portal.state.rules = [makeRule({ ruleName: 'Theirs' })];
    rerender(draw());
    expect(await screen.findByRole('option', { name: 'Theirs' })).toBeTruthy();
  });

  it('tells of a sending only under the rule that has sent it', async () => {
    const rules = [
      makeRule(),
      makeRule({ id: 2, ruleName: 'Same text', details: { chatId: '-1002' } }),
    ];
    const choice = await open(createReportPortal({ rules }));
    await userEvent.click(await screen.findByRole('button', { name: SEND }));
    await screen.findByRole('status');
    await userEvent.selectOptions(choice, 'Same text');
    expect(screen.queryByRole('status')).toBeNull();
    await userEvent.selectOptions(choice, 'Nightly');
    expect((await screen.findByRole('status')).textContent).toContain('"Nightly"');
  });

  it('asks anew for another rule, even when it sends the same text', async () => {
    const details = { triage: true, triageReply: 'Done' };
    const rules = [makeRule({ details }), makeRule({ id: 2, ruleName: 'Same text', details })];
    const portal = createReportPortal({ rules });
    portal.control.fails = ({ url }) => (url.endsWith('previewMessage') ? 'No connection' : '');
    const choice = await open(portal);
    /** One error for the message and one for the reply. */
    await waitFor(() => expect(screen.getAllByText('No connection')).toHaveLength(2));
    portal.control.fails = () => '';
    await userEvent.selectOptions(choice, 'Same text');
    expect(await screen.findByText(/^Hello/)).toBeTruthy();
    expect(await screen.findByText(/^Done/)).toBeTruthy();
    expect(screen.queryByText('No connection')).toBeNull();
  });
});
