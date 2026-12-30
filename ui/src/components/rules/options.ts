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

type Fields = { [name: string]: unknown };

const isFields = (value: unknown): value is Fields =>
  typeof value === 'object' && value !== null && !Array.isArray(value);

/** The caption of a button and the address it opens. Undefined if it is not a button. */
const describeButton = (button: unknown) => {
  if (!isFields(button) || typeof button.text !== 'string') {
    return undefined;
  }
  const addresses = [button, button.web_app, button.login_url]
    .map((place) => isFields(place) && place.url)
    .filter((address) => typeof address === 'string');
  return [`“${button.text}”`, ...addresses].join(' ');
};

/** Returns undefined if the markup is not a list of buttons. It is then shown as it is. */
const describeButtons = (markup: unknown) => {
  const rows = isFields(markup) && markup.inline_keyboard;
  const buttons = Array.isArray(rows) ? rows.flat().map(describeButton) : [];
  return buttons.length && buttons.every(Boolean)
    ? `reply_markup: ${buttons.join(', ')}`
    : undefined;
};

/** The server sets these fields itself, whatever the options say. */
const SET_BY_SERVER = ['chat_id', 'text', 'parse_mode'];

/** Tells people what goes to Telegram besides the text. Empty if there is nothing. */
export const describeOptions = (options: Fields = NO_OPTIONS) =>
  Object.entries(options)
    .filter(([name]) => !SET_BY_SERVER.includes(name))
    .map(
      ([name, value]) =>
        (name === 'reply_markup' && describeButtons(value)) || formatOption([name, value])
    )
    .join(', ');
