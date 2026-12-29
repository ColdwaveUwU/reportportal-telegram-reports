import type { KeyboardEvent, RefObject } from 'react';

import { DefectTypes, LaunchValues, Portal } from '../../types';
import { isComposing } from '../../utils';
import { getTypedKey, groupKeys, isInWholeKey } from './templateKeys';
import { useLeaving } from './useLeaving';

/**
 * The data for the list: the values of the launch in the preview and the defect types of the
 * project.
 */
export interface TextKeys {
  values: LaunchValues;
  defectTypes: DefectTypes;
}

/** The key at the cursor. */
interface TypedKey {
  /** The part of the name before the cursor. */
  text: string;
  /** Whether the key is already complete. Enter must not replace it then. */
  isWhole: boolean;
}

interface KeyListOptions {
  keys: TextKeys;
  /** Whether the list is always open. Typing only filters it then. */
  isListed: boolean;
  /** Inserts a key in the text. */
  insert: (key: string) => void;
}

const describePlace = ({ value, selectionStart }: HTMLTextAreaElement) =>
  `${selectionStart} ${value}`;

/**
 * Controls the list of values under a text field. The list opens while the user types a key. It
 * closes when the user picks a value, presses Escape or leaves the field. Pass the returned
 * handlers to the field, and call "follow" after every change of its text.
 */
export const useKeyList = (
  lib: Portal['lib'],
  field: RefObject<HTMLTextAreaElement>,
  { keys: { values, defectTypes }, isListed, insert }: KeyListOptions
) => {
  const { useRef, useState } = lib.React;
  const [typed, setTyped] = useState<TypedKey | null>(null);
  /**
   * Where the cursor was when Escape closed the list. React may send a "select" event for the same
   * position after that, and it must not open the list again.
   */
  const closedAt = useRef('');
  const close = () => setTyped(null);
  const onBlur = useLeaving(lib, field, close);

  const text = typed?.text || '';
  const groups = isListed || typed ? groupKeys(values, defectTypes, text) : [];
  /** The key that Enter inserts. */
  const first = (text && !typed?.isWhole && groups[0]?.keys[0].key) || null;

  const follow = (target: HTMLTextAreaElement) => {
    if (describePlace(target) === closedAt.current) {
      return;
    }
    closedAt.current = '';
    const { value, selectionStart } = target;
    const key = getTypedKey(value, selectionStart);
    setTyped(key === null ? null : { text: key, isWhole: isInWholeKey(value, selectionStart) });
  };

  const take = (key: string) => {
    insert(key);
    close();
  };

  const onKeyDown = (event: KeyboardEvent<HTMLTextAreaElement>) => {
    if (isComposing(event)) {
      return;
    }
    if (event.key === 'Escape') {
      closedAt.current = describePlace(event.currentTarget);
      close();
    } else if (first && !event.shiftKey && (event.key === 'Enter' || event.key === 'Tab')) {
      event.preventDefault();
      take(first);
    }
  };

  return {
    groups,
    first,
    /** The typed text, if no value matches it. It is empty until the values are loaded. */
    missing: groups.length || !Object.keys(values).length ? '' : text,
    take,
    close,
    follow,
    onKeyDown,
    onBlur,
  };
};
