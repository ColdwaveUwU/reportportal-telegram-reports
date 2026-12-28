import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { expect } from 'vitest';

import { Settings } from '../src/components/settings';
import { createReportPortal } from './reportPortal';

type Portal = ReturnType<typeof createReportPortal>;

/** The tab over the stand-in of ReportPortal. */
export const drawSettings = ({ props: { lib, selectors, actions, utils } }: Portal) => (
  <Settings lib={lib} selectors={selectors} actions={actions} utils={utils} />
);

/** Opens the tab and waits for its rules. */
export const openSettings = async (portal: Portal) => {
  render(drawSettings(portal));
  await screen.findByRole('button', { name: 'Add a rule' });
};

/** Opens the form of the first rule and waits for the first answer of the server. */
export const openRule = async (portal: Portal) => {
  await openSettings(portal);
  await userEvent.click(screen.getAllByRole('button', { name: 'Edit' })[0]);
  await screen.findByText(/characters$/);
};

export const getField = (label: string) => screen.getByLabelText<HTMLInputElement>(label);

export const findField = (label: string) => screen.findByLabelText<HTMLInputElement>(label);

export const getButton = (name: string) => screen.getByRole<HTMLButtonElement>('button', { name });

/** Saves the form, waits for the list and returns what the rule was saved as. */
export const saveRule = async (portal: Portal) => {
  await waitFor(() => expect(getButton('Save').disabled).toBe(false));
  await userEvent.click(getButton('Save'));
  await screen.findByRole('button', { name: 'Add a rule' });
  return portal.getSent('put', 'settings/notification').pop();
};
