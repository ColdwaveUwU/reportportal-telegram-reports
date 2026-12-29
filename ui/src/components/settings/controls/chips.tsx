import type { ReactNode } from 'react';

import controls from './controls.scss';

interface ChipsProps {
  items: ReactNode[];
  onRemove: (index: number) => void;
}

/** The values of a list. A click removes one. */
export const Chips = ({ items, onRemove }: ChipsProps) =>
  items.length ? (
    <div className={`${controls.names} ${controls.chips}`}>
      {items.map((item, index) => (
        <button
          // eslint-disable-next-line react/no-array-index-key -- a chip has no state and no id
          key={index}
          type="button"
          className={controls.name}
          title="Remove"
          onClick={() => onRemove(index)}
        >
          {item} ×
        </button>
      ))}
    </div>
  ) : null;
