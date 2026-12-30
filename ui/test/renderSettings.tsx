import { act, fireEvent, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { expect } from 'vitest';

import { Settings } from '../src/components/settings';
import { createReportPortal } from './reportPortal';

type Portal = ReturnType<typeof createReportPortal>;

/** The Telegram tab with the fake ReportPortal. */
export const drawSettings = ({ props: { lib, selectors, actions, utils } }: Portal) => (
  <Settings lib={lib} selectors={selectors} actions={actions} utils={utils} />
);

/** Opens the tab and waits for the rules. */
export const openSettings = async (portal: Portal) => {
  render(drawSettings(portal));
  await screen.findByRole('button', { name: 'Add a rule' });
};

/** Opens the form of the first rule and waits for its preview. */
export const openRule = async (portal: Portal) => {
  await openSettings(portal);
  await userEvent.click(screen.getAllByRole('button', { name: 'Edit' })[0]);
  await screen.findByText(/characters$/);
};

/** Opens a tab of the form. */
export const openTab = (
  name: 'Bot and chat' | 'Sending' | 'Message' | 'Passed launch' | 'Triage and reply' | 'More'
) => userEvent.click(screen.getByRole('tab', { name: new RegExp(`^${name}`) }));

export const getField = (label: string) => screen.getByLabelText<HTMLInputElement>(label);

export const findField = (label: string) => screen.findByLabelText<HTMLInputElement>(label);

export const getButton = (name: string) => screen.getByRole<HTMLButtonElement>('button', { name });

/** Whether the form says that something in it is not saved. */
export const isChanged = () => Boolean(screen.queryByText('There are unsaved changes.'));

/** The end of the URL of the rules. */
export const RULES = 'settings/notification';

/** The label of the project switch. */
export const SWITCH = 'Send messages about launches to Telegram';

export const getRuleSwitch = () =>
  screen.getByRole<HTMLInputElement>('checkbox', { name: /is active/ });

export const getAutoReport = (rule = 'Nightly') => getField(`Auto-report of the rule ${rule}`);

/** Waits longer than the delay. Use it to check that nothing happens. */
export const waitOut = (delay: number) =>
  act(async () => {
    await new Promise((resolve) => {
      setTimeout(resolve, delay + 50);
    });
  });

/** Sets the text of a field in one step. */
export const setText = (label: string, value: string) =>
  fireEvent.change(getField(label), { target: { value } });

/**
 * Presses a key while an input method (IME) is composing a word. Chrome and Safari report this in
 * different ways.
 */
export const pressWhileComposing = (element: Element, key: string) => {
  fireEvent.keyDown(element, { key, isComposing: true });
  fireEvent.keyDown(element, { key, keyCode: 229 });
};

/**
 * Works like document.execCommand in a browser: types in the active field. jsdom does not have it.
 */
export const typeAsBrowser = (command: string, isShown?: boolean, text = '') => {
  const field = document.activeElement as HTMLTextAreaElement;
  const { selectionStart: start, selectionEnd: end, value } = field;
  const { set } = Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype, 'value') || {};
  set?.call(field, value.slice(0, start) + text + value.slice(end));
  field.setSelectionRange(start + text.length, start + text.length);
  fireEvent.input(field);
  return true;
};

/** Switches to another window: the field gets "blur" but stays the active element. */
export const leaveWindow = (field: Element) => fireEvent.blur(field, { relatedTarget: null });

/** Saves the form, waits for the list and returns the saved rule. */
export const saveRule = async (portal: Portal) => {
  await waitFor(() => expect(getButton('Save').disabled).toBe(false));
  await userEvent.click(getButton('Save'));
  await screen.findByRole('button', { name: 'Add a rule' });
  return portal.getSent('put', RULES).pop();
};
