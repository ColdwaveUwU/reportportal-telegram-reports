import { Portal } from '../../types';
import { putKey } from './templateKeys';
import { typeText } from './typeText';

/**
 * Inserts keys and ready texts in a field. Pass the returned "field" and "onFocus" to the field.
 */
export const useInsertion = (
  { React }: Portal['lib'],
  text: string,
  onChange: (text: string) => void
) => {
  const { useRef } = React;
  const field = useRef<HTMLTextAreaElement>(null);
  /**
   * Before the first click, the cursor is at the start of the text. The user has not chosen that
   * position.
   */
  const wasFocused = useRef(false);

  /**
   * Uses the browser to type the text, so that Ctrl+Z works. If the browser cannot, sets the text
   * directly.
   */
  const put = (changed: string, cursor: number) => {
    if (field.current && typeText(field.current, changed, cursor)) {
      return;
    }
    onChange(changed);
    /** Runs after the render: a new value moves the cursor to the end. */
    setTimeout(() => field.current?.setSelectionRange(cursor, cursor));
  };

  return {
    field,
    onFocus: () => {
      wasFocused.current = true;
    },
    /**
     * Inserts a key at the cursor. If the user has not clicked in the text yet, adds it at the end.
     */
    insert: (key: string) => {
      const { selectionStart, selectionEnd } = (wasFocused.current && field.current) || {
        selectionStart: text.length,
        selectionEnd: text.length,
      };
      const changed = putKey(text, [selectionStart, selectionEnd], key);
      put(changed.text, changed.cursor);
    },
    /** Replaces the whole text and scrolls to its beginning. */
    fill: (sample: string) => {
      put(sample, sample.length);
      field.current?.scrollTo?.(0, 0);
    },
  };
};
