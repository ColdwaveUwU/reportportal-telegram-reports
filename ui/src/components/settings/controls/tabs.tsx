import type { KeyboardEvent, ReactNode } from 'react';

import common from '../../common/common.scss';
import { Portal } from '../../types';
import controls from './controls.scss';

export interface Tab<Id extends string> {
  id: Id;
  title: string;
  /** A short state after the title. Empty if there is nothing to tell. */
  state: string;
  /** Whether something on the tab has to be corrected. It is told in place of the state. */
  isWrong?: boolean;
}

interface TabListProps<Id extends string> {
  lib: Portal['lib'];
  /** The ids of the tabs and of their panels begin with it. */
  name: string;
  label: string;
  tabs: Tab<Id>[];
  chosen: Id;
  onChoose: (id: Id) => void;
}

const STEPS: { [key: string]: number } = { ArrowLeft: -1, ArrowRight: 1 };

/** The row of tabs. The arrow keys go from tab to tab. */
export const TabList = <Id extends string>({
  lib,
  name,
  label,
  tabs,
  chosen,
  onChoose,
}: TabListProps<Id>) => {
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
    <div ref={list} role="tablist" aria-label={label} className={controls.tabs}>
      {tabs.map(({ id, title, state, isWrong = false }) => (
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
          {(isWrong || state) && (
            <>
              {' '}
              <span className={isWrong ? controls.wrong : controls.state}>
                {isWrong ? 'to correct' : state}
              </span>
            </>
          )}
        </button>
      ))}
    </div>
  );
};

interface TabPanelProps {
  /** The same as of the row of tabs. */
  name: string;
  id: string;
  chosen: string;
  children: ReactNode;
}

/**
 * The content of a tab. It stays in the page while another tab is open, so it keeps its state.
 * The browser plays the animation each time the panel is shown again.
 */
export const TabPanel = ({ name, id, chosen, children }: TabPanelProps) => (
  <div
    id={`${name}-${id}`}
    role="tabpanel"
    className={common.appear}
    aria-labelledby={`${name}-${id}-tab`}
    hidden={id !== chosen}
  >
    {children}
  </div>
);
