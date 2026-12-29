/**
 * Parses a text as JSON, or returns it as it is. A number that JavaScript cannot store exactly
 * stays a text.
 */
const parseValue = (text: string): unknown => {
  try {
    const value = JSON.parse(text);
    return typeof value === 'number' && String(value) !== text ? text : value;
  } catch {
    return text;
  }
};

/**
 * Writes an option as name:value, so that parseOption reads the same value back. A text that looks
 * like JSON is put in quotes.
 */
export const formatOption = ([name, value]: [string, unknown]) => {
  const isPlain =
    typeof value === 'string' && value === value.trim() && parseValue(value) === value;
  return `${name}:${isPlain ? value : JSON.stringify(value)}`;
};

/**
 * Reads an option from name:value. The value can be any JSON. A name without a value means true.
 */
export const parseOption = (text: string): [string, unknown] => {
  const separator = text.indexOf(':');
  return separator > 0
    ? [text.slice(0, separator).trim(), parseValue(text.slice(separator + 1).trim())]
    : [text, true];
};

const NO_OPTIONS = {};

export const formatOptions = (options: { [name: string]: unknown } = NO_OPTIONS) =>
  Object.entries(options).map(formatOption);

export const parseOptions = (texts: string[]) => Object.fromEntries(texts.map(parseOption));
