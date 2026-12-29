import type { KeyboardEvent, Ref } from 'react';

import common from '../../common/common.scss';
import { useLatestAnswer } from '../../common/useLatestAnswer';
import { Portal } from '../../types';
import { getMistakeId, isComposing } from '../../utils';

/** The search starts when the text has not changed for this many milliseconds. */
export const SEARCH_DELAY = 300;
const NOTHING: string[] = [];

interface HintedInputProps {
  lib: Portal['lib'];
  id: string;
  label: string;
  value: string;
  placeholder: string;
  /** Suggestions that need no search. */
  options: string[];
  /** Searches for more suggestions. */
  search?: ((text: string) => Promise<string[]>) | null;
  /**
   * What the search depends on besides the text, for example the key of an attribute. When it
   * changes, the old suggestions are dropped.
   */
  place?: string;
  isDisabled?: boolean;
  /** Must also be shown by the Mistake component with the same id. */
  mistake?: string;
  inputRef?: Ref<HTMLInputElement>;
  onType: (text: string) => void;
  /** Called when the user picks a suggestion. */
  onChoose: (value: string) => void;
  onEnter: () => void;
}

/**
 * Whether the user picked the value from the list of the browser. Chrome sends no inputType then,
 * other browsers send insertReplacementText. A typed value is different: the user may continue it,
 * for example from "branch" to "branch?".
 */
const isChosen = ({ inputType }: InputEvent) => !inputType || inputType === 'insertReplacementText';

/** A text field with suggestions. */
export const HintedInput = ({
  lib,
  id,
  label,
  value,
  placeholder,
  options,
  search = null,
  place = '',
  isDisabled = false,
  mistake = '',
  inputRef = null,
  onType,
  onChoose,
  onEnter,
}: HintedInputProps) => {
  const { useMemo, useState } = lib.React;
  const [result, setResult] = useState({ place, values: NOTHING });
  const found = result.place === place ? result.values : NOTHING;
  const [isFocused, setFocused] = useState(false);
  const searched = value.trim();

  useLatestAnswer(lib, {
    key: search && isFocused && searched ? JSON.stringify([place, searched]) : null,
    delay: SEARCH_DELAY,
    ask: async () => (search ? search(searched) : NOTHING),
    onAnswer: (values) => setResult({ place, values }),
    /** The field works without suggestions, so a failed search is ignored. */
    onFailure: () => {},
  });

  /**
   * There can be thousands of options. They are cached, so that typing in other fields stays fast.
   */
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
        <span className={common.label}>{label}</span>
        <input
          id={id}
          ref={inputRef}
          className={common.input}
          value={value}
          placeholder={placeholder}
          disabled={isDisabled}
          list={`${id}-options`}
          autoComplete="off"
          aria-invalid={Boolean(mistake)}
          aria-describedby={getMistakeId(id, mistake)}
          onFocus={() => setFocused(true)}
          onBlur={() => setFocused(false)}
          onChange={({ target, nativeEvent }) => {
            const isOffered = options.includes(target.value) || found.includes(target.value);
            (isOffered && isChosen(nativeEvent as InputEvent) ? onChoose : onType)(target.value);
          }}
          onKeyDown={(event: KeyboardEvent) => {
            if (event.key === 'Enter' && !isComposing(event)) {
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
