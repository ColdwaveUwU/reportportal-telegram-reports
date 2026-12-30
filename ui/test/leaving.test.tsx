import { act, fireEvent, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';

import {
  findField,
  getButton,
  getField,
  isChanged,
  openRule,
  openSettings,
  RULES,
  setText,
} from './renderSettings';
import { createReportPortal, makeRule } from './reportPortal';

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

  it('keeps a new question when the window of the last one tells late that it is closed', async () => {
    await openRule(createReportPortal());
    setText('Name', 'Other');
    await userEvent.click(getButton('Back to the rules'));
    const dialog = screen.getByRole<HTMLDialogElement>('dialog', { name: QUESTION });
    dialog.open = false;
    fireEvent.click(addLink().link);
    fireEvent(dialog, new Event('close'));
    expect(screen.getByText(QUESTION)).toBeTruthy();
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
    /** The browser has no question of its own on the way. */
    expect(fireEvent(window, new Event('beforeunload', { cancelable: true }))).toBe(true);
  });

  it('by a link while the rule is being saved waits for that, and does not save it twice', async () => {
    const portal = createReportPortal();
    await openRule(portal);
    const { link, onClick } = addLink();
    setText('Name', 'Other');
    portal.control.holds = ({ method }) => method === 'put';
    fireEvent.click(getButton('Save'));
    fireEvent.click(link);
    await userEvent.click(getButton('Save and leave'));
    expect(onClick).not.toHaveBeenCalled();
    portal.control.holds = () => false;
    await waitFor(() => expect(portal.held).not.toHaveLength(0));
    portal.release();
    await waitFor(() => expect(onClick).toHaveBeenCalledTimes(1));
    expect(portal.getSent('put', RULES)).toHaveLength(1);
  });

  it('is not asked about any more when the rule has been created meanwhile', async () => {
    const portal = createReportPortal();
    await openSettings(portal);
    await userEvent.click(getButton('Add a rule'));
    await findField('Name');
    setText('Name', 'New');
    setText('Chat', '-1005');
    portal.control.holds = ({ method }) => method === 'post';
    fireEvent.click(getButton('Create'));
    await waitFor(() => expect(portal.held).toHaveLength(1));
    fireEvent.click(addLink().link);
    expect(screen.getByText(QUESTION)).toBeTruthy();
    portal.release();
    await screen.findByText('The rule is saved');
    expect(screen.queryByText(QUESTION)).toBeNull();
  });

  it('goes nowhere when the server refuses to save', async () => {
    const portal = createReportPortal();
    await openRule(portal);
    const { link, onClick } = addLink();
    setText('Name', 'Other');
    portal.control.fails = ({ method, url }) =>
      method === 'put' && url.endsWith(RULES) ? 'Refused' : '';
    fireEvent.click(link);
    await userEvent.click(getButton('Save and leave'));
    expect(await screen.findByText('Refused')).toBeTruthy();
    expect(onClick).not.toHaveBeenCalled();
    expect(getField('Name').value).toBe('Other');
  });

  it('does not offer to save before the condition is checked', async () => {
    const portal = createReportPortal({ rules: [makeRule({ details: { condition: '1 > 0' } })] });
    await openRule(portal);
    portal.control.holds = ({ url }) => url.endsWith('previewMessage');
    setText('Condition', '2 > 0');
    await userEvent.click(getButton('Back to the rules'));
    expect(getButton('Save and leave').disabled).toBe(true);
  });

  describe('by the buttons of the browser', () => {
    const FORM = '#demo/settings/telegram';
    /** The addresses that ReportPortal has opened. */
    let opened: string[] = [];
    const onMove = () => opened.push(window.location.hash);

    /** ReportPortal has begun to listen before the form was opened, so nothing hides its event. */
    const open = async () => {
      window.history.pushState(null, '', '#demo/launches');
      window.history.pushState(null, '', FORM);
      window.addEventListener('hashchange', onMove);
      await openRule(createReportPortal());
      setText('Name', 'Other');
      opened = [];
    };

    /** The browser tells about a step before it is taken. Returns whether the step is cancelled. */
    const step = (navigation: EventTarget, facts: object, cancelable = true) => {
      const event = Object.assign(new Event('navigate', { cancelable }), facts);
      act(() => {
        navigation.dispatchEvent(event);
      });
      return event.defaultPrevented;
    };

    afterEach(() => {
      window.removeEventListener('hashchange', onMove);
      vi.unstubAllGlobals();
      window.history.pushState(null, '', '/');
    });

    it('puts the address back before ReportPortal reads it, until the user agrees', async () => {
      await open();
      window.history.back();
      expect(await screen.findByText(QUESTION)).toBeTruthy();
      expect(window.location.hash).toBe(FORM);
      await userEvent.click(getButton('Stay'));
      expect(getField('Name').value).toBe('Other');
      window.history.back();
      await screen.findByText(QUESTION);
      expect(opened.filter((address) => address !== FORM)).toEqual([]);
      await userEvent.click(getButton('Leave without saving'));
      await waitFor(() => expect(opened[opened.length - 1]).toBe('#demo/launches'));
    });

    it('cancels the step itself where the browser can', async () => {
      const navigation = Object.assign(new EventTarget(), { traverseTo: vi.fn() });
      vi.stubGlobal('navigation', navigation);
      await open();
      const back = {
        navigationType: 'traverse',
        hashChange: true,
        destination: { url: '/#demo/launches', key: 'before', sameDocument: true },
      };
      expect(step(navigation, back)).toBe(true);
      await userEvent.click(getButton('Stay'));
      expect(navigation.traverseTo).not.toHaveBeenCalled();
      expect(step(navigation, back)).toBe(true);
      await userEvent.click(getButton('Leave without saving'));
      expect(navigation.traverseTo).toHaveBeenCalledWith('before');
      expect(step(navigation, back), 'on the way').toBe(false);
    });

    it('cancels a typed address too, and goes there when the user agrees', async () => {
      const navigation = new EventTarget();
      vi.stubGlobal('navigation', navigation);
      await open();
      const destination = { url: '#demo/dashboard', key: '', sameDocument: true };
      const typed = { navigationType: 'push', hashChange: true, destination };
      expect(step(navigation, typed)).toBe(true);
      expect(window.location.hash).toBe(FORM);
      await userEvent.click(getButton('Leave without saving'));
      expect(window.location.hash).toBe('#demo/dashboard');
    });

    it('asks nothing about steps that lose nothing or that it cannot cancel', async () => {
      const navigation = new EventTarget();
      vi.stubGlobal('navigation', navigation);
      await open();
      const destination = { url: '/', key: 'a', sameDocument: true };
      const ownChange = { navigationType: 'push', hashChange: false, destination };
      expect(step(navigation, ownChange)).toBe(false);
      /** The browser has a question of its own about another document. */
      const away = { ...destination, sameDocument: false };
      const leaving = { navigationType: 'traverse', hashChange: false, destination: away };
      expect(step(navigation, leaving)).toBe(false);
      const back = { navigationType: 'traverse', hashChange: true, destination };
      expect(step(navigation, back, false)).toBe(false);
      expect(screen.queryByText(QUESTION)).toBeNull();
    });

    it('asks again when the page has stayed after all', async () => {
      await open();
      const { link } = addLink();
      fireEvent.click(link);
      await userEvent.click(getButton('Leave without saving'));
      fireEvent.click(link);
      expect(screen.queryByText(QUESTION)).toBeNull();
      await new Promise((resolve) => {
        setTimeout(resolve, 1100);
      });
      fireEvent.click(link);
      expect(screen.getByText(QUESTION)).toBeTruthy();
    });
  });

  it('does not hold a link that opens another page, nor the closing without a question', async () => {
    await openRule(createReportPortal());
    const { link, onClick } = addLink();
    setText('Name', 'Other');
    fireEvent.click(link, { ctrlKey: true });
    fireEvent.click(link, { shiftKey: true });
    fireEvent.click(link, { altKey: true });
    link.target = '_blank';
    fireEvent.click(link);
    expect(onClick).toHaveBeenCalledTimes(4);
    expect(screen.queryByText(QUESTION)).toBeNull();
    expect(fireEvent(window, new Event('beforeunload', { cancelable: true }))).toBe(false);
    await userEvent.click(getButton('Back to the rules'));
    await userEvent.click(getButton('Leave without saving'));
    await screen.findByRole('button', { name: 'Add a rule' });
    expect(fireEvent(window, new Event('beforeunload', { cancelable: true }))).toBe(true);
  });
});
