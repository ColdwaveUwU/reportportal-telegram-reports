import { fireEvent, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';

import {
  findField,
  getButton,
  getField,
  leaveWindow,
  openRule,
  openSettings,
  openTab,
  pressWhileComposing,
  setText,
  typeAsBrowser,
} from './renderSettings';
import { createReportPortal, makeRule } from './reportPortal';

const openText = async (template: string) => {
  await openRule(
    createReportPortal({ rules: [makeRule({ details: { messageTemplate: template } })] })
  );
  await openTab('Message');
  return getField('Message template');
};

describe('a key typed in a text', () => {
  it('is taken by Enter and by Tab, but not by Shift with them', async () => {
    const template = await openText('');
    await userEvent.clear(template);
    await userEvent.type(template, '{{na{Tab}');
    expect(template.value).toBe('{name}');
    await userEvent.clear(template);
    await userEvent.type(template, '{{na{Enter}');
    expect(template.value).toBe('{name}');
    await userEvent.clear(template);
    await userEvent.type(template, '{{na{Shift>}{Enter}{/Shift}');
    expect(template.value).toBe('{na\n');
  });

  it('is not taken by Enter when it is whole: the cursor only stands in it', async () => {
    const template = await openText('{name}');
    await userEvent.click(template);
    await userEvent.keyboard('{ArrowLeft}{ArrowLeft}{ArrowLeft}{Enter}');
    expect(template.value).toBe('{na\nme}');
  });

  it('is not taken while a word is being composed', async () => {
    const template = await openText('');
    await userEvent.clear(template);
    await userEvent.type(template, '{{na');
    pressWhileComposing(template, 'Enter');
    pressWhileComposing(template, 'Tab');
    expect(template.value).toBe('{na');
  });
});

describe('a text put in a field', () => {
  afterEach(() => {
    Reflect.deleteProperty(document, 'execCommand');
  });

  /** Ctrl+Z cannot undo a text that the code sets directly. */
  it('is typed by the browser, and only what is new in it', async () => {
    const type = vi.fn(typeAsBrowser);
    Object.assign(document, { execCommand: type });
    const template = await openText('🟢 {na} 🔴');
    await userEvent.click(template);
    template.setSelectionRange(6, 6);
    await userEvent.click(getButton('name Desktop Tests'));
    expect(template.value).toBe('🟢 {name} 🔴');
    expect(type.mock.calls).toEqual([['insertText', false, 'me']]);
    expect([template.selectionStart, template.selectionEnd]).toEqual([9, 9]);
  });

  it('is put there by the page when the browser cannot type, and the cursor stands after it', async () => {
    const template = await openText('Hello');
    await userEvent.click(getButton('name Desktop Tests'));
    expect(template.value).toBe('Hello{name}');
    expect(document.activeElement).toBe(template);
    template.setSelectionRange(5, 5);
    await userEvent.click(getButton('name Desktop Tests'));
    expect(template.value).toBe('Hello{name}{name}');
    await waitFor(() => expect(template.selectionStart).toBe(11));
    expect(template.selectionEnd).toBe(11);
  });

  it('is a ready message as well, and my text can be brought back', async () => {
    const type = vi.fn(typeAsBrowser);
    Object.assign(document, { execCommand: type });
    const template = await openText('🟢 mine');
    const scroll = vi.fn();
    Object.assign(template, { scrollTo: scroll });
    await userEvent.click(getButton('Полное'));
    expect(template.value).toMatch(/^<b>ЗАПУСК ЗАВЕРШЁН/);
    /** The cursor is at the end, but the text is scrolled to its beginning. */
    expect(scroll).toHaveBeenLastCalledWith(0, 0);
    await userEvent.click(getButton('Полное'));
    expect(template.value).toMatch(/^<b>ЗАПУСК ЗАВЕРШЁН/);
    await userEvent.click(getButton('Bring back my text'));
    expect(template.value).toBe('🟢 mine');
    expect(type).toHaveBeenCalledTimes(2);
  });

  it('is a ready reply too', async () => {
    const type = vi.fn(typeAsBrowser);
    Object.assign(document, { execCommand: type });
    await openRule(createReportPortal({ rules: [makeRule({ details: { triage: true } })] }));
    await openTab('Triage and reply');
    fireEvent.click(screen.getByText('Edit the reply'));
    await userEvent.click(getButton('Русский'));
    expect(getField('Reply when the triage is done').value).toMatch(/^✅ <b>Разбор закончен/);
    expect(type).toHaveBeenCalledTimes(1);
  });
});

describe('the list of values under the condition', () => {
  const countLists = () =>
    screen.getAllByText('Launch').filter((heading) => !heading.closest('[hidden]')).length;

  it.each(['by Escape', 'when the field is left', 'by the click that leaves it'])(
    'is closed %s',
    async (way) => {
      const details = { condition: '1 > 0' };
      await openRule(createReportPortal({ rules: [makeRule({ details })] }));
      await openTab('Sending');
      await userEvent.type(getField('Condition'), ' {{na');
      expect(countLists()).toBe(1);
      if (way === 'by Escape') {
        await userEvent.keyboard('{Escape}');
      } else if (way === 'when the field is left') {
        await userEvent.tab({ shift: true });
      } else {
        const user = userEvent.setup();
        await user.pointer({ keys: '[MouseLeft>]', target: getField('Name') });
        /** The list stays open until the mouse button is released. */
        expect(countLists()).toBe(1);
        await user.pointer({ keys: '[/MouseLeft]', target: getField('Name') });
      }
      expect(countLists()).toBe(0);
    }
  );

  it('stays closed when the key that closed it tells where the cursor is', async () => {
    const details = { condition: '1 > 0' };
    await openRule(createReportPortal({ rules: [makeRule({ details })] }));
    await openTab('Sending');
    const condition = getField('Condition');
    condition.focus();
    /**
     * This is how pasting works: no key is pressed, so React does not know the new cursor position.
     */
    setText('Condition', '1 > 0 {na');
    expect(countLists()).toBe(1);
    fireEvent.keyDown(condition, { key: 'Escape' });
    fireEvent.keyUp(condition, { key: 'Escape' });
    expect(countLists()).toBe(0);
  });

  it('stays while its heading is pressed and while the user looks into another window', async () => {
    const details = { condition: '1 > 0' };
    await openRule(createReportPortal({ rules: [makeRule({ details })] }));
    await openTab('Sending');
    const condition = getField('Condition');
    await userEvent.type(condition, ' {{na');
    await userEvent.click(screen.getAllByText('Launch')[0]);
    expect(document.activeElement).toBe(condition);
    leaveWindow(condition);
    expect(countLists()).toBe(1);
    /** Tab without Shift would insert the first value. */
    await userEvent.tab({ shift: true });
    expect(countLists()).toBe(0);
  });

  it('does not hold the Tab key', async () => {
    await openText('');
    expect(getButton('name Desktop Tests').tabIndex).toBe(-1);
    /** Tab also stops at a scrollable element if nothing inside it can get the focus. */
    expect(screen.getAllByText('Launch')[0].closest('[tabindex="-1"]')).toBeTruthy();
  });

  it('is opened again when the cursor has gone and come back, and is closed by a choice', async () => {
    const details = { condition: '1 > 0' };
    await openRule(createReportPortal({ rules: [makeRule({ details })] }));
    await openTab('Sending');
    const condition = getField('Condition');
    await userEvent.type(condition, ' {{na');
    await userEvent.keyboard('{Escape}');
    expect(countLists()).toBe(0);
    await userEvent.keyboard('{Home}');
    expect(countLists()).toBe(0);
    await userEvent.keyboard('{End}');
    expect(countLists()).toBe(1);
    await userEvent.click(screen.getAllByRole('button', { name: 'name Desktop Tests' })[0]);
    expect(condition.value).toBe('1 > 0 {name}');
    expect(countLists()).toBe(0);
  });

  it('says that nothing is found only when the values are known', async () => {
    const portal = createReportPortal();
    portal.control.holds = ({ url }) => url.endsWith('previewMessage');
    await openSettings(portal);
    await userEvent.click(getButton('Edit'));
    await userEvent.type(await findField('Message template'), '{{zzz');
    expect(screen.queryByText(/^No value has/)).toBeNull();
    await waitFor(() => expect(portal.held).not.toHaveLength(0));
    /** If typing is slow, the page requests the preview more than once. */
    portal.control.holds = () => false;
    portal.release();
    expect(await screen.findByText('No value has “zzz” in its name')).toBeTruthy();
  });
});
