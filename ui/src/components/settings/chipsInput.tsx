import common from '../common/common.scss';
import { ExtensionProps } from '../common/types';
import styles from './settings.scss';

interface ChipsInputProps {
  lib: ExtensionProps['lib'];
  id: string;
  label: string;
  values: string[];
  /** What to offer while a value is typed. */
  options: string[];
  placeholder: string;
  onChange: (values: string[]) => void;
}

/** Whether a value came from the list of the browser at once. What is typed may go on: "branch" to "branch?". */
const isChosen = ({ inputType }: InputEvent) => !inputType || inputType === 'insertReplacementText';

/** A list of values: one is added by Enter, by leaving the field or by choosing an offered one. */
export const ChipsInput = ({
  lib,
  id,
  label,
  values,
  options,
  placeholder,
  onChange,
}: ChipsInputProps) => {
  const [text, setText] = lib.React.useState('');

  const add = (value: string) => {
    const added = value.trim();
    if (added && !values.includes(added)) {
      onChange([...values, added]);
    }
    setText('');
  };

  return (
    <>
      <label htmlFor={id}>
        <span className={common.label}>{label}</span>
        <input
          id={id}
          className={common.input}
          value={text}
          placeholder={placeholder}
          list={`${id}-options`}
          autoComplete="off"
          onChange={({ target, nativeEvent }) => {
            const isOffered = options.includes(target.value);
            (isOffered && isChosen(nativeEvent as InputEvent) ? add : setText)(target.value);
          }}
          onBlur={() => add(text)}
          onKeyDown={(event) => {
            if (event.key === 'Enter') {
              event.preventDefault();
              add(text);
            }
          }}
        />
      </label>
      <datalist id={`${id}-options`}>
        {options
          .filter((option) => !values.includes(option))
          .map((option) => (
            <option key={option} value={option}>
              {option}
            </option>
          ))}
      </datalist>
      {values.length > 0 && (
        <div className={`${common.names} ${styles.chips}`}>
          {values.map((value) => (
            <button
              key={value}
              type="button"
              className={common.name}
              title="Remove"
              onClick={() => onChange(values.filter((item) => item !== value))}
            >
              {value} ×
            </button>
          ))}
        </div>
      )}
    </>
  );
};
