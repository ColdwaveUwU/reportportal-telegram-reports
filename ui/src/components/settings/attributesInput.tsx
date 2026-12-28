import { findAttributeKeys, findAttributeValues } from '../common/api';
import common from '../common/common.scss';
import { HintedInput } from '../common/hintedInput';
import { Attribute, ExtensionProps } from '../common/types';
import { Chips } from './chips';
import styles from './settings.scss';

/** An attribute that is being typed. */
export interface AttributeDraft {
  key: string;
  value: string;
}

export const EMPTY_DRAFT: AttributeDraft = { key: '', value: '' };

const NO_OPTIONS: string[] = [];

interface AttributesInputProps {
  lib: ExtensionProps['lib'];
  utils: ExtensionProps['utils'];
  project: string;
  attributes: Attribute[];
  /** The keys to offer at once; more are searched for in ReportPortal. */
  keys: string[];
  draft: AttributeDraft;
  onDraft: (draft: AttributeDraft) => void;
  onChange: (attributes: Attribute[]) => void;
}

/**
 * The launch attributes of a rule. A key and a value have fields of their own, as in ReportPortal, since either may have
 * a colon in it, and an attribute may have no key at all. Those in the list are never written anew.
 */
export const AttributesInput = ({
  lib,
  utils,
  project,
  attributes,
  keys,
  draft,
  onDraft,
  onChange,
}: AttributesInputProps) => {
  const valueInput = lib.React.useRef<HTMLInputElement>(null);
  const key = draft.key.trim();

  const add = (text: string) => {
    const value = text.trim();
    if (!value) {
      return;
    }
    if (!attributes.some((item) => (item.key || '') === key && item.value === value)) {
      onChange([...attributes, key ? { key, value } : { value }]);
    }
    onDraft(EMPTY_DRAFT);
  };

  const goToValue = () => (draft.value.trim() ? add(draft.value) : valueInput.current?.focus());

  return (
    <>
      <div
        className={styles.pair}
        onBlur={({ currentTarget, relatedTarget }) => {
          if (!currentTarget.contains(relatedTarget)) {
            add(draft.value);
          }
        }}
      >
        <div>
          <HintedInput
            lib={lib}
            id="telegram-attribute-key"
            label="Launch attributes: key"
            value={draft.key}
            placeholder="Such as platform; empty for any"
            options={keys}
            search={(text) => findAttributeKeys(utils, project, text)}
            place=""
            isDisabled={false}
            inputRef={null}
            onType={(text) => onDraft({ ...draft, key: text })}
            onChoose={(text) => onDraft({ ...draft, key: text })}
            onEnter={goToValue}
          />
        </div>
        <div>
          <HintedInput
            lib={lib}
            id="telegram-attribute-value"
            label="Value"
            value={draft.value}
            placeholder="Such as linux; Enter adds it"
            options={NO_OPTIONS}
            search={(text) => findAttributeValues(utils, project, key, text)}
            place={key}
            isDisabled={false}
            inputRef={valueInput}
            onType={(text) => onDraft({ ...draft, value: text })}
            onChoose={add}
            onEnter={() => add(draft.value)}
          />
        </div>
      </div>
      <Chips
        items={attributes.map((attribute) => (
          <>
            {attribute.key && <span className={common.key}>{attribute.key}: </span>}
            {attribute.value}
          </>
        ))}
        onRemove={(removed) => onChange(attributes.filter((item, index) => index !== removed))}
      />
    </>
  );
};
