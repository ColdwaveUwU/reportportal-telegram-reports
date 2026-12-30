import type { KeyboardEvent, ReactNode } from 'react';

import { Portal } from '../../types';
import controls from './controls.scss';

export interface Tab<Id extends string> {
  id: Id;
  title: string;
  /** A short state after the title. Empty if there is nothing to tell. */
  state: string;
  content: ReactNode;
}

interface TabsProps<Id extends string> {
  lib: Portal['lib'];
  /** The ids of the elements begin with it. */
  name: string;
  label: string;
  tabs: Tab<Id>[];
  chosen: Id;
  onChoose: (id: Id) => void;
}

const STEPS: { [key: string]: number } = { ArrowLeft: -1, ArrowRight: 1 };

/**
 * Shows one of several parts. The others stay in the page but hidden, so they keep their state. The
 * arrow keys go from tab to tab.
 */
export const Tabs = <Id extends string>({
  lib,
  name,
  label,
  tabs,
  chosen,
  onChoose,
}: TabsProps<Id>) => {
  const { useRef } = lib.React;
  const list = useRef<HTMLDivElement>(null);

  const onKeyDown = (event: KeyboardEvent) => {
    const step = STEPS[event.key];
    /** With a modifier the arrows belong to the browser: Alt and Left goes back. */
    if (!step || event.altKey || event.ctrlKey || event.metaKey || event.shiftKey) {
      return;
    }
    event.preventDefault();
    const next = (tabs.findIndex(({ id }) => id === chosen) + step + tabs.length) % tabs.length;
    onChoose(tabs[next].id);
    list.current?.querySelectorAll('button')[next].focus();
  };

  return (
    <>
      <div ref={list} role="tablist" aria-label={label} className={controls.tabs}>
        {tabs.map(({ id, title, state }) => (
          <button
            key={id}
            id={`${name}-${id}-tab`}
            type="button"
            role="tab"
            className={controls.tab}
            aria-selected={id === chosen}
            aria-controls={`${name}-${id}`}
            tabIndex={id === chosen ? 0 : -1}
            onClick={() => onChoose(id)}
            onKeyDown={onKeyDown}
          >
            {title}
            {state && <span className={controls.state}>{state}</span>}
          </button>
        ))}
      </div>
      {tabs.map(({ id, content }) => (
        <div
          key={id}
          id={`${name}-${id}`}
          role="tabpanel"
          aria-labelledby={`${name}-${id}-tab`}
          hidden={id !== chosen}
        >
          {content}
        </div>
      ))}
    </>
  );
};
