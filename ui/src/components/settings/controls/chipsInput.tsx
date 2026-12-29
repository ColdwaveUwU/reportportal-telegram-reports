import { Portal } from '../../types';
import { isFieldLeft } from '../../utils';
import { addValue } from './addValue';
import { Chips } from './chips';
import { HintedInput } from './hintedInput';

interface ChipsInputProps {
  lib: Portal['lib'];
  id: string;
  label: string;
  values: string[];
  /** The text in the field that is not in the list yet. */
  draft: string;
  /** Suggestions that need no search. */
  options: string[];
  /** Searches for more suggestions. */
  search?: ((text: string) => Promise<string[]>) | null;
  placeholder: string;
  isDisabled?: boolean;
  onDraft: (draft: string) => void;
  onChange: (values: string[]) => void;
}

/**
 * A field for a list of values. A value is added by Enter, by leaving the field or by choosing a
 * suggestion.
 */
export const ChipsInput = ({
  lib,
  id,
  label,
  values,
  draft,
  options,
  search = null,
  placeholder,
  isDisabled = false,
  onDraft,
  onChange,
}: ChipsInputProps) => {
  const { useMemo } = lib.React;
  const offered = useMemo(
    () => options.filter((option) => !values.includes(option)),
    [options, values]
  );

  const add = (value: string) => {
    const added = addValue(values, value);
    if (added !== values) {
      onChange(added);
    }
    onDraft('');
  };

  return (
    <div onBlur={(event) => isFieldLeft(event) && add(draft)}>
      <HintedInput
        lib={lib}
        id={id}
        label={label}
        value={draft}
        placeholder={placeholder}
        options={offered}
        search={search}
        isDisabled={isDisabled}
        onType={onDraft}
        onChoose={add}
        onEnter={() => add(draft)}
      />
      <Chips
        items={values}
        onRemove={(removed) => onChange(values.filter((value, index) => index !== removed))}
      />
    </div>
  );
};
