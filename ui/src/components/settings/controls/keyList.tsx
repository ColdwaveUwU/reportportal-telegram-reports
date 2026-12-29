import controls from './controls.scss';
import { groupKeys } from './templateKeys';

interface KeyListProps {
  groups: ReturnType<typeof groupKeys>;
  /** The key that Enter inserts. It is highlighted. */
  first: string | null;
  onChoose: (key: string) => void;
}

/**
 * The list of values that can be inserted in a text. Keyboard users find a value by typing, so Tab
 * skips the buttons. A mouse press does not move the focus out of the text.
 */
export const KeyList = ({ groups, first, onChoose }: KeyListProps) => (
  // eslint-disable-next-line jsx-a11y/no-static-element-interactions -- the press only keeps the focus in the text
  <div className={controls.keys} tabIndex={-1} onMouseDown={(event) => event.preventDefault()}>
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
