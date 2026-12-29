import { findAttributeKeys, findAttributeValues } from '../../common/api';
import { Attribute } from '../../rules/types';
import { Portal } from '../../types';
import { isFieldLeft } from '../../utils';
import { Chips } from '../controls/chips';
import { HintedInput } from '../controls/hintedInput';
import { addAttribute, Drafts, NO_DRAFTS } from './drafts';
import styles from './form.scss';

const NO_OPTIONS: string[] = [];

interface AttributesInputProps {
  portal: Portal;
  attributes: Attribute[];
  /** Suggested keys. The field also searches in ReportPortal. */
  keys: string[];
  draft: Drafts['attribute'];
  mistake: string;
  onDraft: (draft: Drafts['attribute']) => void;
  onChange: (attributes: Attribute[]) => void;
}

/**
 * The launch attributes of a rule. The key and the value have separate fields, because both can
 * contain a colon. The key can be empty. The page never changes the attributes that are already in
 * the list.
 */
export const AttributesInput = ({
  portal,
  attributes,
  keys,
  draft,
  mistake,
  onDraft,
  onChange,
}: AttributesInputProps) => {
  const { lib } = portal;
  const { useRef } = lib.React;
  const valueInput = useRef<HTMLInputElement>(null);
  const key = draft.key.trim();

  const add = (text: string) => {
    if (!text.trim()) {
      return;
    }
    const added = addAttribute(attributes, { key, value: text });
    if (added !== attributes) {
      onChange(added);
    }
    onDraft(NO_DRAFTS.attribute);
  };

  const goToValue = () => (draft.value.trim() ? add(draft.value) : valueInput.current?.focus());

  return (
    <>
      <div
        className={styles.pair}
        onBlur={(event) => {
          if (isFieldLeft(event) && !event.currentTarget.contains(event.relatedTarget)) {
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
            search={(text) => findAttributeKeys(portal, text)}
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
            search={(text) => findAttributeValues(portal, key, text)}
            place={key}
            mistake={mistake}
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
            {attribute.key && <span className={styles.key}>{attribute.key}: </span>}
            {attribute.value}
          </>
        ))}
        onRemove={(removed) => onChange(attributes.filter((item, index) => index !== removed))}
      />
    </>
  );
};
