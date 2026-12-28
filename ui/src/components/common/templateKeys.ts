import { DefectTypes, LaunchValues } from './types';

export interface TemplateKey {
  key: string;
  value: string;
  /** What the project calls a defect type; its key has only the locator. */
  name?: string;
}

/** A key that is being typed: from its brace to the cursor; a format after the key is not a part of it. */
const TYPED_KEY = /\$?\{([#/]?)([^{}?|\n]*)(\??)$/;
const REST_OF_KEY = /^[^{}?|\n]*(\??(?:\|[^{}\n]*)?)\}/;

const RESULTS = /^(statistics\$executions\$|passingRate$)/;
const DEFECTS = /^statistics\$defects\$/;
const ATTRIBUTES = /^attributes(\.|$)/;
const CHANGES = /^(newFailures|fixed$)/;
const PREVIOUS = /^previous\./;
const PREVIOUS_SHOWN = 3;

/** Every defect type of the project, those the launch does not have included, and what the launch has besides them. */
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

/** The values a template can show, in groups; only those with the given text in the key or in the name. */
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

/** The part of a key typed right before the cursor; null when the cursor is not in a key. */
export const getTypedKey = (text: string, cursor: number) =>
  TYPED_KEY.exec(text.slice(0, cursor))?.[2] ?? null;

/** Whether the cursor is inside of a key that is whole already: it is only looked at, not typed. */
export const isInWholeKey = (text: string, cursor: number) =>
  /^[^{}?|\n]+\??(\|[^{}\n]*)?\}/.test(text.slice(cursor));

/** Puts a key in place of the selected text, or of the key being typed there. Returns the cursor after it as well. */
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
