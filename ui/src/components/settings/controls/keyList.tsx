import { Portal } from '../../types';
import controls from './controls.scss';
import { groupKeys } from './templateKeys';

interface KeyListProps {
  lib: Portal['lib'];
  groups: ReturnType<typeof groupKeys>;
  /** The key that Enter inserts. It is highlighted. */
  first: string | null;
  onChoose: (key: string) => void;
}

/**
 * The list of values that can be inserted in a text. Keyboard users find a value by typing, so Tab
 * skips the buttons. A mouse press does not move the focus out of the text.
 */
export const KeyList = ({ lib, groups, first, onChoose }: KeyListProps) => {
  const { useEffect, useRef } = lib.React;
  const list = useRef<HTMLDivElement>(null);
  const isFound = first !== null;

  /** While the user types a key, the list must not stay under the buttons of the form. */
  useEffect(() => {
    if (isFound) {
      list.current?.scrollIntoView?.({ block: 'nearest' });
    }
  }, [isFound]);

  return (
    // eslint-disable-next-line jsx-a11y/no-static-element-interactions -- the press only keeps the focus in the text
    <div
      ref={list}
      className={`${controls.keys} ${isFound ? controls.found : ''}`}
      tabIndex={-1}
      onMouseDown={(event) => event.preventDefault()}
    >
      {groups.map(({ title, keys }) => (
        <div key={title} className={controls.names}>
          <span className={controls.group}>{title}</span>
          {keys.map(({ key, value, name }) => (
            <button
              key={key}
              type="button"
              className={`${controls.name} ${key === first ? controls.first : ''}`}
              title={value}
              tabIndex={-1}
              onClick={() => onChoose(key)}
            >
              {key}
              <span className={controls.value}>{name ? `${name}: ${value}` : value}</span>
            </button>
          ))}
        </div>
      ))}
    </div>
  );
};
