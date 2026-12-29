import { DefectTypes, LaunchValues } from '../../types';

interface TemplateKey {
  key: string;
  value: string;
  /** The name of a defect type in the project. The key has only its locator. */
  name?: string;
}

/**
 * Matches an unfinished key from its brace to the cursor. A format after "|" is not part of the
 * key.
 */
const TYPED_KEY = /\$?\{([#/]?)([^{}?|\n]*)(\??)$/;
const REST_OF_KEY = /^[^{}?|\n]*(\??(?:\|[^{}\n]*)?)\}/;

const RESULTS = /^(statistics\$executions\$|passingRate$)/;
const DEFECTS = /^statistics\$defects\$/;
const ATTRIBUTES = /^attributes(\.|$)/;
const CHANGES = /^(newFailures|fixed$)/;
const PREVIOUS = /^previous\./;
const PREVIOUS_SHOWN = 3;

/**
 * All defect types of the project, even if the launch has no such defects. Also adds the defect
 * values that belong to no known type.
 */
const listDefects = (values: LaunchValues, defectTypes: DefectTypes): TemplateKey[] => {
  const known = Object.entries(defectTypes).flatMap(([group, types]) => {
    const prefix = `statistics$defects$${group.toLowerCase()}$`;
    return [{ locator: 'total', longName: undefined }, ...types].map(({ locator, longName }) => ({
      key: prefix + locator,
      value: values[prefix + locator] || '0',
      name: longName,
    }));
  });
  const others = Object.entries(values)
    .filter(([name]) => DEFECTS.test(name) && !known.some(({ key }) => key === name))
    .map(([key, value]) => ({ key, value }));
  return [...known, ...others];
};

/**
 * Sorts the values into groups for the list. Keeps only those whose key or name contains the text.
 */
export const groupKeys = (values: LaunchValues, defectTypes: DefectTypes, text: string) => {
  const keys = Object.entries(values).map(([key, value]): TemplateKey => ({ key, value }));
  const pick = (group: RegExp) => keys.filter(({ key }) => group.test(key));
  const others = [RESULTS, DEFECTS, ATTRIBUTES, CHANGES, PREVIOUS];
  const searched = text.toLowerCase();
  return [
    { title: 'Launch', keys: keys.filter(({ key }) => !others.some((group) => group.test(key))) },
    { title: 'Results', keys: pick(RESULTS) },
    { title: 'Defects', keys: listDefects(values, defectTypes) },
    { title: 'Attributes', keys: pick(ATTRIBUTES) },
    { title: 'Since the previous launch', keys: pick(CHANGES) },
    {
      title: 'The previous launch: any value of a launch after “previous.”',
      keys: pick(PREVIOUS).slice(0, searched ? undefined : PREVIOUS_SHOWN),
    },
  ]
    .map((group) => ({
      ...group,
      keys: group.keys.filter(({ key, name = '' }) =>
        `${key} ${name}`.toLowerCase().includes(searched)
      ),
    }))
    .filter((group) => group.keys.length);
};

/** Returns the part of the key before the cursor, or null if the cursor is not in a key. */
export const getTypedKey = (text: string, cursor: number) =>
  TYPED_KEY.exec(text.slice(0, cursor))?.[2] ?? null;

/** Whether the key under the cursor is already complete. */
export const isInWholeKey = (text: string, cursor: number) =>
  /^[^{}?|\n]+\??(\|[^{}\n]*)?\}/.test(text.slice(cursor));

/**
 * Inserts a key instead of the selected text or of the unfinished key. Returns the new text and the
 * position after the key.
 */
export const putKey = (text: string, selection: [number, number], key: string) => {
  const before = text.slice(0, selection[0]);
  const after = text.slice(selection[1]);
  const isTyped = TYPED_KEY.test(before);
  const rest = isTyped ? REST_OF_KEY.exec(after) : null;
  const start = isTyped
    ? before.replace(
        TYPED_KEY,
        (braces, sign, typed, mark) => `{${sign}${key}${mark}${rest?.[1] || ''}}`
      )
    : `${before}{${key}}`;
  return { text: start + after.slice(rest?.[0].length || 0), cursor: start.length };
};

const ATTRIBUTE = 'attributes.';

export const getAttributeKey = (attribute: string) => ATTRIBUTE + attribute;

/** The attribute keys of a launch, taken from its values. */
export const listAttributes = (values: LaunchValues) =>
  Object.keys(values)
    .filter((key) => key.startsWith(ATTRIBUTE))
    .map((key) => key.slice(ATTRIBUTE.length));
