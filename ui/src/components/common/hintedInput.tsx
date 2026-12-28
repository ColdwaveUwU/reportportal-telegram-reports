import type { KeyboardEvent, Ref } from 'react';

import styles from './common.scss';
import { ExtensionProps } from './types';

const DELAY = 300;
const NOTHING: string[] = [];

interface HintedInputProps {
  lib: ExtensionProps['lib'];
  id: string;
  label: string;
  value: string;
  placeholder: string;
  /** What to offer at once, without a search. */
  options: string[];
  /** Finds more to offer by the typed text; null when there is nowhere to search. */
  search: ((text: string) => Promise<string[]>) | null;
  /** Where the search looks, such as the key of an attribute: what was found in another place is not offered. */
  place: string;
  isDisabled: boolean;
  inputRef: Ref<HTMLInputElement>;
  onType: (text: string) => void;
  /** Gets an offered value taken from the list. */
  onChoose: (value: string) => void;
  onEnter: () => void;
}

/** Whether a value came from the list of the browser at once. What is typed may go on: "branch" to "branch?". */
const isChosen = ({ inputType }: InputEvent) => !inputType || inputType === 'insertReplacementText';

/** A field that offers values while one is typed. */
export const HintedInput = ({
  lib,
  id,
  label,
  value,
  placeholder,
  options,
  search,
  place,
  isDisabled,
  inputRef,
  onType,
  onChoose,
  onEnter,
}: HintedInputProps) => {
  const { useEffect, useMemo, useState } = lib.React;
  const [result, setResult] = useState({ place, values: NOTHING });
  const found = result.place === place ? result.values : NOTHING;
  const [isFocused, setFocused] = useState(false);
  const searched = value.trim();

  useEffect(() => {
    if (!search || !isFocused || !searched) {
      return undefined;
    }
    let outdated = false;
    const timer = setTimeout(() => {
      search(searched)
        .then((values) => !outdated && setResult({ place, values }))
        .catch(() => {});
    }, DELAY);
    return () => {
      outdated = true;
      clearTimeout(timer);
    };
  }, [searched, place, isFocused]);

  /** There may be thousands of them, so they are not drawn again with every letter typed elsewhere in the form. */
  const offered = useMemo(
    () =>
      Array.from(new Set([...options, ...found])).map((option) => (
        <option key={option} value={option}>
          {option}
        </option>
      )),
    [options, found]
  );

  return (
    <>
      <label htmlFor={id}>
        <span className={styles.label}>{label}</span>
        <input
          id={id}
          ref={inputRef}
          className={styles.input}
          value={value}
          placeholder={placeholder}
          disabled={isDisabled}
          list={`${id}-options`}
          autoComplete="off"
          onFocus={() => setFocused(true)}
          onBlur={() => setFocused(false)}
          onChange={({ target, nativeEvent }) => {
            const isOffered = options.includes(target.value) || found.includes(target.value);
            (isOffered && isChosen(nativeEvent as InputEvent) ? onChoose : onType)(target.value);
          }}
          onKeyDown={(event: KeyboardEvent) => {
            if (event.key === 'Enter') {
              event.preventDefault();
              onEnter();
            }
          }}
        />
      </label>
      <datalist id={`${id}-options`}>{offered}</datalist>
    </>
  );
};
