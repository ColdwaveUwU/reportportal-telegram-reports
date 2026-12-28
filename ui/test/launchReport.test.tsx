import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';

import { LaunchReport } from '../src/components/launchReport';
import { createReportPortal, makeLaunch, makeRule } from './reportPortal';

const PROD = [{ key: 'env', value: 'prod' }];
const DEV = [{ key: 'env', value: 'dev' }];
const LAUNCH = makeLaunch(35, { attributes: DEV });
const SEND = 'Send to the chat of the rule';

const open = async (portal: ReturnType<typeof createReportPortal>) => {
  const { lib, selectors, actions, utils } = portal.props;
  render(
    <LaunchReport lib={lib} selectors={selectors} actions={actions} utils={utils} item={LAUNCH} />
  );
  await userEvent.click(screen.getByRole('button', { name: 'Send to Telegram' }));
  const choice = screen.getByLabelText<HTMLSelectElement>('Notification rule');
  await waitFor(() => expect(choice.options[0].textContent).not.toBe('Loading...'));
  return choice;
};

describe('the window of a launch', () => {
  it('chooses the rule that fits by the name, the attributes and the switch (1)', async () => {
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

  it('has no reply for a rule without the triage', async () => {
    await open(createReportPortal());
    await screen.findByText(/^Hello/);
    expect(screen.queryByText('The reply after the triage')).toBeNull();
  });

  it('chooses nothing when no rule fits, so nothing can be sent by a slip (1)', async () => {
    const portal = createReportPortal({ rules: [makeRule({ attributes: PROD })] });
    const choice = await open(portal);
    expect(choice.value).toBe('');
    expect(choice.selectedOptions[0].textContent).toBe('Choose a rule');
    expect(screen.queryByRole('button', { name: SEND })).toBeNull();
    await userEvent.selectOptions(choice, 'Nightly');
    expect(await screen.findByRole('button', { name: SEND })).toBeTruthy();
  });

  it('does not send by another rule until its message is shown (4)', async () => {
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
  ])('is offered to a %s (administrator: %s) as the server allows (10)', (role, isAdmin, count) => {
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
});
