import type { ReactNode } from 'react';

import common from '../common/common.scss';
import styles from './settings.scss';

interface ChipsProps {
  items: ReactNode[];
  onRemove: (index: number) => void;
}

/** What has been added to a list; a click on one takes it away. */
export const Chips = ({ items, onRemove }: ChipsProps) =>
  items.length ? (
    <div className={`${common.names} ${styles.chips}`}>
      {items.map((item, index) => (
        <button
          // eslint-disable-next-line react/no-array-index-key
          key={index}
          type="button"
          className={common.name}
          title="Remove"
          onClick={() => onRemove(index)}
        >
          {item} ×
        </button>
      ))}
    </div>
  ) : null;
