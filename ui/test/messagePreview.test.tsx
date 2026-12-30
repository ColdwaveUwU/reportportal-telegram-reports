import { act, cleanup, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';

import { PREVIEW_DELAY } from '../src/components/common/messagePreview';
import { getButton, openRule, setText, waitOut } from './renderSettings';
import { createReportPortal, makeRule, Request } from './reportPortal';

const SEND = 'Send to the chat of the rule';
const isPreview = ({ url }: Request) => url.endsWith('previewMessage');

describe('the message of the preview', () => {
  it('gives way to the reason of a failure and comes back with the next text', async () => {
    const portal = createReportPortal();
    await openRule(portal);
    portal.control.fails = (request) => (isPreview(request) ? 'Server error' : '');
    setText('Message template', 'One');
    expect(await screen.findByText('Server error')).toBeTruthy();
    expect(screen.queryByRole('button', { name: SEND })).toBeNull();
    portal.control.fails = () => '';
    setText('Message template', 'Two');
    /** Neither the old reason nor the message before it says anything about the new text. */
    expect(screen.queryByText('Server error')).toBeNull();
    expect(screen.getByText('The message is being prepared...')).toBeTruthy();
    expect(await screen.findByText('Two / launch 35')).toBeTruthy();
  });

  it('is not sent with a problem in it', async () => {
    await openRule(createReportPortal({ preview: { problems: ['there is no value "nam"'] } }));
    expect(screen.getByText('Cannot be sent: there is no value "nam"')).toBeTruthy();
    expect(getButton(SEND).disabled).toBe(true);
  });

  it('is said to be sent only while it is the one that was sent', async () => {
    const portal = createReportPortal();
    await openRule(portal);
    portal.control.holds = ({ url }) => url.endsWith('sendReport');
    expect(screen.queryByText(/first, then this message can be sent/)).toBeNull();
    await userEvent.click(getButton(SEND));
    expect(getButton('Sending...').disabled).toBe(true);
    setText('Message template', 'Changed');
    await screen.findByText('Changed / launch 35');
    await act(async () => portal.release());
    await waitFor(() => expect(getButton(SEND).disabled).toBe(false));
    expect(screen.queryByRole('status')).toBeNull();
    portal.control.holds = isPreview;
    setText('Message template', 'Hello');
    await waitFor(() => expect(portal.held).toHaveLength(1));
    /** The form has the sent text again, but the preview still shows the previous one. */
    expect(screen.getByText('Changed / launch 35')).toBeTruthy();
    expect(screen.queryByRole('status')).toBeNull();
    await act(async () => portal.release());
    expect((await screen.findByRole('status')).textContent).toContain('Sent to the chat');
  });

  it('is not asked for when the form is left, and nothing complains', async () => {
    const complaint = vi.spyOn(console, 'error').mockImplementation(() => {});
    const portal = createReportPortal();
    await openRule(portal);
    portal.control.holds = isPreview;
    setText('Message template', 'One');
    await waitFor(() => expect(portal.held).toHaveLength(1));
    setText('Message template', 'Two');
    cleanup();
    const before = portal.requests.length;
    await act(async () => portal.release());
    await waitOut(PREVIEW_DELAY);
    expect(portal.requests).toHaveLength(before);
    expect(complaint).not.toHaveBeenCalled();
    complaint.mockRestore();
  });

  it('lets a rule be saved when the preview that checks its condition has failed', async () => {
    const portal = createReportPortal({ rules: [makeRule({ details: { condition: '1 > 0' } })] });
    await openRule(portal);
    portal.control.fails = (request) => (isPreview(request) ? 'Server error' : '');
    setText('Condition', '2 > 0');
    expect(getButton('Save').disabled).toBe(true);
    await screen.findByText('It could not be checked.');
    expect(getButton('Save').disabled).toBe(false);
  });
});
