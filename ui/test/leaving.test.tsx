import { fireEvent, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';

import { getButton, getField, isChanged, openRule, RULES, setText } from './renderSettings';
import { createReportPortal } from './reportPortal';

const QUESTION = 'Leave without saving?';

/** A link of ReportPortal, outside the page of the plugin. */
const addLink = () => {
  const link = document.createElement('a');
  link.href = '#demo/launches';
  link.textContent = 'Launches of ReportPortal';
  const onClick = vi.fn((event: Event) => event.preventDefault());
  link.addEventListener('click', onClick);
  document.body.append(link);
  return { link, onClick };
};

afterEach(() => document.querySelectorAll('body > a').forEach((link) => link.remove()));

describe('leaving the form', () => {
  it('asks nothing while there is nothing to lose', async () => {
    await openRule(createReportPortal());
    const { link, onClick } = addLink();
    fireEvent.click(link);
    expect(onClick).toHaveBeenCalledTimes(1);
    expect(fireEvent(window, new Event('beforeunload', { cancelable: true }))).toBe(true);
    await userEvent.click(getButton('Back to the rules'));
    expect(screen.queryByText(QUESTION)).toBeNull();
    expect(await screen.findByRole('button', { name: 'Add a rule' })).toBeTruthy();
  });

  it('warns about unsaved changes, and the user may stay with them', async () => {
    await openRule(createReportPortal());
    setText('Name', 'Other');
    await userEvent.click(getButton('Back to the rules'));
    const dialog = screen.getByRole<HTMLDialogElement>('dialog', { name: QUESTION });
    expect(dialog.open).toBe(true);
    await userEvent.click(getButton('Stay'));
    expect(screen.queryByText(QUESTION)).toBeNull();
    expect(getField('Name').value).toBe('Other');
    expect(isChanged()).toBe(true);
  });

  it('may save the changes on the way', async () => {
    const portal = createReportPortal();
    await openRule(portal);
    setText('Name', 'Other');
    await userEvent.click(getButton('Back to the rules'));
    await userEvent.click(getButton('Save and leave'));
    expect(await screen.findByText('Other')).toBeTruthy();
    expect(screen.queryByText(QUESTION)).toBeNull();
    expect(portal.getSent('put', RULES)).toMatchObject([{ ruleName: 'Other' }]);
  });

  it('goes nowhere when the changes cannot be saved', async () => {
    const portal = createReportPortal();
    await openRule(portal);
    const { link, onClick } = addLink();
    setText('Name', '');
    fireEvent.click(link);
    await userEvent.click(getButton('Save and leave'));
    expect(screen.queryByText(QUESTION)).toBeNull();
    expect(document.activeElement).toBe(getField('Name'));
    expect(onClick).not.toHaveBeenCalled();
    expect(portal.getSent('put', RULES)).toEqual([]);
  });

  it('by a link of ReportPortal waits for the answer and then goes there', async () => {
    const portal = createReportPortal();
    await openRule(portal);
    const { link, onClick } = addLink();
    setText('Name', 'Other');
    fireEvent.click(link);
    expect(onClick).not.toHaveBeenCalled();
    await userEvent.click(getButton('Stay'));
    expect(onClick).not.toHaveBeenCalled();
    fireEvent.click(link);
    await userEvent.click(getButton('Leave without saving'));
    expect(onClick).toHaveBeenCalledTimes(1);
    expect(portal.getSent('put', RULES)).toEqual([]);
    fireEvent.click(link);
    await userEvent.click(getButton('Save and leave'));
    await waitFor(() => expect(onClick).toHaveBeenCalledTimes(2));
    expect(portal.getSent('put', RULES)).toHaveLength(1);
  });

  it('does not hold a link that opens another page, nor the closing without a question', async () => {
    await openRule(createReportPortal());
    const { link, onClick } = addLink();
    setText('Name', 'Other');
    fireEvent.click(link, { ctrlKey: true });
    link.target = '_blank';
    fireEvent.click(link);
    expect(onClick).toHaveBeenCalledTimes(2);
    expect(screen.queryByText(QUESTION)).toBeNull();
    expect(fireEvent(window, new Event('beforeunload', { cancelable: true }))).toBe(false);
  });
});
