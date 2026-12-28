import type { KeyboardEvent, ReactNode } from 'react';

import styles from './common.scss';
import { getTypedKey, groupKeys, isInWholeKey, putKey } from './templateKeys';
import { DefectTypes, ExtensionProps, LaunchValues } from './types';

interface KeyedTextProps {
  lib: ExtensionProps['lib'];
  id: string;
  label: string;
  text: string;
  placeholder: string;
  className: string;
  /** The values of the launch chosen for the preview. */
  values: LaunchValues;
  defectTypes: DefectTypes;
  /** Whether the values are listed all the time, not only while a key is typed. */
  isListed: boolean;
  onChange: (text: string) => void;
  /** What stands under the text. */
  children: ReactNode;
}

/**
 * A text with values of a launch in braces. A click on a value puts it where the cursor is, in place of the key there; a
 * part of a name typed after a brace narrows the list, and Enter takes the first of it.
 */
export const KeyedText = ({
  lib,
  id,
  label,
  text,
  placeholder,
  className,
  values,
  defectTypes,
  isListed,
  onChange,
  children,
}: KeyedTextProps) => {
  const { useRef, useState } = lib.React;
  const textArea = useRef<HTMLTextAreaElement>(null);
  /** A text nobody has clicked into has its cursor at the start, which is no place chosen by the user. */
  const wasFocused = useRef(false);
  const [typed, setTyped] = useState<string | null>(null);
  const [isWhole, setWhole] = useState(false);
  const isOpen = isListed || typed !== null;
  const groups = isOpen ? groupKeys(values, defectTypes, typed || '') : [];
  const first = !isWhole && typed && groups[0]?.keys[0].key;

  const follow = ({ value, selectionStart }: HTMLTextAreaElement) => {
    setTyped(getTypedKey(value, selectionStart));
    setWhole(isInWholeKey(value, selectionStart));
  };

  const insert = (key: string) => {
    const { selectionStart, selectionEnd } = (wasFocused.current && textArea.current) || {
      selectionStart: text.length,
      selectionEnd: text.length,
    };
    const changed = putKey(text, [selectionStart, selectionEnd], key);
    onChange(changed.text);
    setTyped(null);
    setTimeout(() => {
      textArea.current?.focus();
      textArea.current?.setSelectionRange(changed.cursor, changed.cursor);
    });
  };

  const takeFirst = (event: KeyboardEvent) => {
    if (first && !event.shiftKey && (event.key === 'Enter' || event.key === 'Tab')) {
      event.preventDefault();
      insert(first);
    }
  };

  return (
    <>
      <label className={styles.field} htmlFor={id}>
        <span className={styles.label}>{label}</span>
        <textarea
          id={id}
          ref={textArea}
          className={`${styles.input} ${styles.code} ${className}`}
          value={text}
          placeholder={placeholder}
          spellCheck={false}
          onChange={({ target }) => {
            onChange(target.value);
            follow(target);
          }}
          onFocus={() => {
            wasFocused.current = true;
          }}
          onSelect={({ currentTarget }) => follow(currentTarget)}
          onKeyDown={takeFirst}
        />
      </label>
      {children}
      {groups.length > 0 && (
        <div className={styles.keys}>
          {groups.map(({ title, keys }) => (
            <div key={title} className={styles.names}>
              <span className={styles.group}>{title}</span>
              {keys.map(({ key, value, name }) => (
                <button
                  key={key}
                  type="button"
                  className={`${styles.name} ${key === first ? styles.first : ''}`}
                  title={value}
                  onMouseDown={(event) => event.preventDefault()}
                  onClick={() => insert(key)}
                >
                  {key}
                  <span className={styles.value}>{name ? `${name}: ${value}` : value}</span>
                </button>
              ))}
            </div>
          ))}
        </div>
      )}
      {typed && !groups.length && Object.keys(values).length > 0 && (
        <p className={styles.hint}>No value has “{typed}” in its name</p>
      )}
    </>
  );
};
