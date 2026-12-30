import type { ReactNode } from 'react';

import common from '../../common/common.scss';
import { Portal } from '../../types';
import { getMistakeId } from '../../utils';
import controls from './controls.scss';
import { Fold } from './fold';
import { KeyList } from './keyList';
import { findSample, Sample, SampleButtons } from './sampleButtons';
import { useInsertion } from './useInsertion';
import { TextKeys, useKeyList } from './useKeyList';

interface KeyedTextProps {
  lib: Portal['lib'];
  id: string;
  label: string;
  text: string;
  placeholder: string;
  className: string;
  keys: TextKeys;
  /**
   * Whether the list is always visible. Otherwise it is visible only while the user types a key.
   */
  isListed?: boolean;
  /** The caller must show it in an element with the id from getMistakeId. */
  mistake?: string;
  /** Ready texts that the user can insert. */
  samples?: Sample[];
  /**
   * If it is set, the field is in a fold under the ready texts. The fold opens by itself only for a
   * text of the user, and not before isReady.
   */
  fold?: { title: string; isReady: boolean; heading?: string } | null;
  onChange: (text: string) => void;
  /** Shown between the field and the list. */
  children?: ReactNode;
}

const NO_SAMPLES: Sample[] = [];

/**
 * A text field where the user can insert values of a launch, such as {name}. A click on a value
 * inserts it at the cursor. The user can also type "{" and a part of a name. The list then shows
 * only matching values, and Enter inserts the first one.
 */
export const KeyedText = ({
  lib,
  id,
  label,
  text,
  placeholder,
  className,
  keys,
  isListed = false,
  mistake = '',
  samples = NO_SAMPLES,
  fold = null,
  onChange,
  children = null,
}: KeyedTextProps) => {
  const { field, onFocus, insert, fill } = useInsertion(lib, text, onChange);
  const { groups, first, missing, take, close, follow, onKeyDown, onBlur } = useKeyList(
    lib,
    field,
    { keys, isListed, insert }
  );

  const editor = (
    <label className={common.field} htmlFor={id}>
      <span className={common.label}>{label}</span>
      <textarea
        id={id}
        ref={field}
        className={`${common.input} ${controls.code} ${className}`}
        value={text}
        placeholder={placeholder}
        spellCheck={false}
        aria-invalid={Boolean(mistake)}
        aria-describedby={getMistakeId(id, mistake)}
        onChange={({ target }) => {
          onChange(target.value);
          follow(target);
        }}
        onFocus={onFocus}
        onSelect={({ currentTarget }) => follow(currentTarget)}
        onBlur={onBlur}
        onKeyDown={onKeyDown}
      />
    </label>
  );
  const buttons = samples.length > 0 && (
    <SampleButtons
      lib={lib}
      label={label}
      template={text}
      samples={samples}
      onChange={(sample) => {
        fill(sample);
        close();
      }}
    />
  );
  const help = (
    <>
      {children}
      {groups.length > 0 && <KeyList lib={lib} groups={groups} first={first} onChoose={take} />}
      {missing && <p className={controls.hint}>No value has “{missing}” in its name</p>}
    </>
  );

  if (!fold) {
    return (
      <>
        {editor}
        {buttons}
        {help}
      </>
    );
  }
  return (
    <>
      {fold.heading && <span className={common.label}>{fold.heading}</span>}
      {buttons}
      <Fold lib={lib} title={fold.title} isNeeded={fold.isReady && !findSample(samples, text)}>
        {editor}
        {help}
      </Fold>
    </>
  );
};
