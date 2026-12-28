import { HintedInput } from '../common/hintedInput';
import { ExtensionProps } from '../common/types';
import { Chips } from './chips';

interface ChipsInputProps {
  lib: ExtensionProps['lib'];
  id: string;
  label: string;
  values: string[];
  /** What to offer while a value is typed. */
  options: string[];
  /** Finds more to offer; null when there is nowhere to search. */
  search: ((text: string) => Promise<string[]>) | null;
  placeholder: string;
  isDisabled: boolean;
  onChange: (values: string[]) => void;
}

/** A list of values: one is added by Enter, by leaving the field or by choosing an offered one. */
export const ChipsInput = ({
  lib,
  id,
  label,
  values,
  options,
  search,
  placeholder,
  isDisabled,
  onChange,
}: ChipsInputProps) => {
  const { useMemo, useState } = lib.React;
  const [text, setText] = useState('');
  const offered = useMemo(
    () => options.filter((option) => !values.includes(option)),
    [options, values]
  );

  const add = (value: string) => {
    const added = value.trim();
    if (added && !values.includes(added)) {
      onChange([...values, added]);
    }
    setText('');
  };

  return (
    <div onBlur={() => add(text)}>
      <HintedInput
        lib={lib}
        id={id}
        label={label}
        value={text}
        placeholder={placeholder}
        options={offered}
        search={search}
        place=""
        isDisabled={isDisabled}
        inputRef={null}
        onType={setText}
        onChoose={add}
        onEnter={() => add(text)}
      />
      <Chips
        items={values}
        onRemove={(removed) => onChange(values.filter((value, index) => index !== removed))}
      />
    </div>
  );
};
