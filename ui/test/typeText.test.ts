import { afterEach, beforeEach, expect, it, vi } from 'vitest';

import { typeText } from '../src/components/settings/controls/typeText';
import { typeAsBrowser } from './renderSettings';

const type = vi.fn(typeAsBrowser);
let field: HTMLTextAreaElement;

beforeEach(() => {
  field = document.body.appendChild(document.createElement('textarea'));
  Object.assign(document, { execCommand: type });
});

afterEach(() => {
  field.remove();
  type.mockClear();
  Reflect.deleteProperty(document, 'execCommand');
});

/** The first two emoji start with the same half. The next two end with the same half. */
it.each([
  ['a🔴b', 'a🟢b', 'insertText', '🟢'],
  ['a\u{1F300}b', 'a\u{1F700}b', 'insertText', '\u{1F700}'],
  ['a {name} b', 'a  b', 'delete', ''],
  ['aa', 'aaa', 'insertText', 'a'],
  ['', 'new', 'insertText', 'new'],
])('makes "%s" to "%s" by one command', (before, after, command, text) => {
  field.value = before;
  expect(typeText(field, after, 1)).toBe(true);
  expect(field.value).toBe(after);
  expect(type.mock.calls).toEqual([[command, false, text]]);
  expect([field.selectionStart, field.selectionEnd]).toEqual([1, 1]);
});

/** With an empty selection, the "delete" command would remove the letter before the cursor. */
it('does nothing for the text that is there already', () => {
  field.value = 'same';
  expect(typeText(field, 'same', 4)).toBe(true);
  expect(type).not.toHaveBeenCalled();
});

it('tells when the browser cannot type', () => {
  type.mockReturnValueOnce(false);
  expect(typeText(field, 'new', 3)).toBe(false);
  Reflect.deleteProperty(document, 'execCommand');
  expect(typeText(field, 'new', 3)).toBe(false);
});
