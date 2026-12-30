import { fireEvent, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';

import {
  findField,
  getButton,
  getField,
  getRuleSwitch,
  openSettings,
  setText,
} from './renderSettings';
import { createReportPortal, makeRule } from './reportPortal';

describe('the focus of the keyboard', () => {
  const press = async (name: string) => {
    getButton(name).focus();
    await userEvent.keyboard('{Enter}');
  };
  const expectFocus = (find: () => Element) =>
    waitFor(() => expect(document.activeElement).toBe(find()));

  it('goes to the question about a deletion, back to its button and then to the list', async () => {
    const portal = createReportPortal();
    await openSettings(portal);
    await press('Delete');
    await expectFocus(() => screen.getByText('Delete the rule?'));
    await press('Keep');
    await expectFocus(() => getButton('Delete'));
    await press('Delete');
    await press('Delete');
    await screen.findByText(/^There are no rules yet/);
    await expectFocus(() => screen.getByRole('group', { name: 'Rules' }));
  });

  it('goes back to the button when Escape keeps the rule', async () => {
    const portal = createReportPortal();
    await openSettings(portal);
    await press('Delete');
    await expectFocus(() => screen.getByText('Delete the rule?'));
    await userEvent.keyboard('{Enter}');
    expect(screen.getByText('Delete the rule?')).toBeTruthy();
    await userEvent.keyboard('{Escape}');
    expect(screen.queryByText('Delete the rule?')).toBeNull();
    await expectFocus(() => getButton('Delete'));
    expect(portal.state.rules).toHaveLength(1);
  });

  it('leaves the question alone while Escape is pressed in the form of another rule', async () => {
    await openSettings(
      createReportPortal({ rules: [makeRule(), makeRule({ id: 2, ruleName: 'Web' })] })
    );
    await userEvent.click(screen.getAllByRole('button', { name: 'Delete' })[0]);
    await userEvent.click(getButton('Edit'));
    await findField('Name');
    await userEvent.keyboard('{Escape}');
    await press('Back to the rules');
    expect(await screen.findByText('Delete the rule?')).toBeTruthy();
  });

  it('goes into the form and back to the button of the same rule', async () => {
    const portal = createReportPortal({
      rules: [makeRule(), makeRule({ id: 2, ruleName: 'Web' })],
    });
    await openSettings(portal);
    const getEdit = () => screen.getAllByRole('button', { name: 'Edit' })[1];
    getEdit().focus();
    await userEvent.keyboard('{Enter}');
    await expectFocus(() => screen.getByRole('heading', { name: 'Web' }));
    await press('Back to the rules');
    await expectFocus(getEdit);
    await userEvent.keyboard('{Enter}');
    await findField('Name');
    setText('Chat', '-1002');
    await press('Save');
    await screen.findByRole('button', { name: 'Add a rule' });
    await expectFocus(getEdit);
  });

  it('goes back to the button when the form is not opened', async () => {
    const portal = createReportPortal();
    await openSettings(portal);
    portal.control.holds = ({ method }) => method === 'get';
    portal.control.fails = ({ method }) => (method === 'get' ? 'No connection' : '');
    await press('Edit');
    /**
     * A browser removes the focus from a disabled button. jsdom does not, and blur() does nothing
     * there, so the test moves the focus itself.
     */
    getRuleSwitch().focus();
    getRuleSwitch().blur();
    expect(document.activeElement).toBe(document.body);
    portal.release();
    await screen.findByText('No connection');
    await expectFocus(() => getButton('Edit'));
  });

  it('goes to the button of a rule that has been created', async () => {
    await openSettings(createReportPortal());
    await press('Add a rule');
    await findField('Name');
    setText('Name', 'New');
    setText('Chat', '-1005');
    await press('Create');
    await expectFocus(() => screen.getByRole('heading', { name: 'New' }));
    await press('Back to the rules');
    await expectFocus(() => screen.getAllByRole('button', { name: 'Edit' })[1]);
  });

  it('is not taken away from where the user has gone meanwhile', async () => {
    const rules = [makeRule(), makeRule({ id: 2, ruleName: 'Web' })];
    const portal = createReportPortal({ rules });
    await openSettings(portal);
    await userEvent.click(screen.getAllByRole('button', { name: 'Delete' })[0]);
    portal.control.holds = ({ method }) => method === 'delete';
    await userEvent.click(screen.getAllByRole('button', { name: 'Delete' })[0]);
    getField('Rule Web is active').focus();
    portal.release();
    await waitFor(() => expect(screen.queryByText('Nightly')).toBeNull());
    await waitFor(() => expect(getButton('Edit').disabled).toBe(false));
    expect(document.activeElement).toBe(getField('Rule Web is active'));
  });

  it('is given once: what the user leaves later is left', async () => {
    await openSettings(createReportPortal());
    await press('Delete');
    await press('Keep');
    await expectFocus(() => getButton('Delete'));
    getButton('Delete').blur();
    /** Any action that renders the list again. */
    fireEvent.click(getRuleSwitch());
    await waitFor(() => expect(getRuleSwitch().checked).toBe(false));
    await waitFor(() => expect(getButton('Edit').disabled).toBe(false));
    expect(document.activeElement).toBe(document.body);
  });

  it.each(['Add a rule', 'Copy'])('goes back to "%s" when nothing is saved', async (name) => {
    await openSettings(createReportPortal());
    await press(name);
    await findField('Name');
    await press('Back to the rules');
    await expectFocus(() => getButton(name));
  });
});
