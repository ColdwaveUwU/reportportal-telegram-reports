import type { ReactNode } from 'react';

import { Portal } from '../../types';
import controls from './controls.scss';

interface FoldProps {
  lib: Portal['lib'];
  title: string;
  /** Whether the content is important now. When this becomes true, the fold opens by itself. */
  isNeeded: boolean;
  children: ReactNode;
}

/** Hides fields that most users do not need. It never closes by itself. */
export const Fold = ({ lib, title, isNeeded, children }: FoldProps) => {
  const { useEffect, useState } = lib.React;
  const [isOpen, setOpen] = useState(isNeeded);

  useEffect(() => {
    if (isNeeded) {
      setOpen(true);
    }
  }, [isNeeded]);

  return (
    <details
      className={controls.fold}
      open={isOpen}
      onToggle={({ currentTarget }) => setOpen(currentTarget.open)}
    >
      <summary>{title}</summary>
      {children}
    </details>
  );
};
