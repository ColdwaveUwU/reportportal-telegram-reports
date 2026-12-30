/** Describes one setting of a rule. */
interface Setting<Value> {
  /**
   * Converts a saved value to the type that the form uses. Returns undefined if the server would
   * use its default instead. ReportPortal does not check the types, so a rule saved through the API
   * can have any.
   */
  read: (value: unknown) => Value | undefined;
  /** Which previews depend on the setting. They are requested again when it changes. */
  preview: 'message' | 'reply' | 'both' | 'none';
  /** Whether two rules do different things if only this setting differs. */
  tellsApart: 'always' | 'never' | 'whenBothHaveIt';
  /**
   * Whether the setting works only with the triage. It stays in the rule while the triage is off.
   */
  isOfTriage: boolean;
  /**
   * Whether the server has a default. The server returns it with a preview, and the form shows it.
   */
  hasDefault: boolean;
}

/**
 * Reads a saved value as a text. An object has no text of its own, and String({ toString: 1 }) even
 * throws an error. So an object counts as absent, and one broken rule does not hide the others.
 */
export const toText = (value: unknown) => (typeof value === 'object' ? undefined : String(value));
const toOptional = (value: unknown) => {
  const text = toText(value);
  return text?.trim() ? text : undefined;
};
const toSwitch = (value: unknown): boolean | undefined =>
  toText(value)?.trim() === 'true' || undefined;
const toKeys = (value: unknown) =>
  Array.isArray(value)
    ? value.map(toText).filter((key): key is string => key !== undefined)
    : undefined;
const toOptions = (value: unknown) =>
  typeof value === 'object' && !Array.isArray(value)
    ? (value as { [name: string]: unknown })
    : undefined;

/**
 * The usual values. A line of the table lists only the differences. isOfTriage is not here on
 * purpose: every setting must state it, because no test would notice a missing one.
 */
const COMMON = {
  preview: 'none',
  tellsApart: 'always',
  hasDefault: false,
} as const;

/**
 * The settings with a default on the server. They go to both previews, and the answer has the
 * defaults.
 */
const DEFAULTED = { ...COMMON, preview: 'both', hasDefault: true } as const;

/**
 * All settings of a rule. The types RuleDetails and RuleDefaults come from this table. It also
 * decides what the previews contain and which rules are twins. To add a
 * setting, add a line here, a field in the form and a name in contract.json.
 */
export const RULE_SETTINGS = {
  chatId: { ...COMMON, read: toText, isOfTriage: false },
  /** Each encryption gives another result, so two encrypted tokens cannot be compared. */
  apiKey: { ...COMMON, read: toText, tellsApart: 'never', isOfTriage: false },
  /** Any other parameters of the sendMessage method of the Telegram Bot API. */
  telegramOptions: { ...COMMON, read: toOptions, isOfTriage: false },
  /**
   * Auto-report: the rule sends a message after each finished launch. Otherwise the rule is only
   * sent by hand.
   */
  automatic: { ...COMMON, read: toSwitch, tellsApart: 'never', isOfTriage: false },
  /**
   * The own condition of the user. If it is absent, sendCase decides. The preview tells whether the
   * launch meets it.
   */
  condition: { ...COMMON, read: toOptional, preview: 'message', isOfTriage: false },
  /**
   * The attributes that the previous launch must share. A key with "?" at the end is preferred, not
   * required. When the form saves a rule without this setting, it writes the default of the server.
   * So a rule without it can be a twin of a rule that has it.
   */
  comparedBy: { ...DEFAULTED, read: toKeys, tellsApart: 'whenBothHaveIt', isOfTriage: false },
  /** The time zone of the dates: a name or an offset. */
  timeZone: { ...DEFAULTED, read: toText, isOfTriage: false },
  /** The language of month and day names. */
  language: { ...DEFAULTED, read: toText, isOfTriage: false },
  /** The HTML of one test in the list of new failures, with {name} and {link}. */
  failureLine: { ...DEFAULTED, read: toText, isOfTriage: false },
  messageTemplate: { ...COMMON, preview: 'message', read: toText, isOfTriage: false },
  /** The message about a passed launch. If it is absent, such a launch has the same message. */
  passedTemplate: { ...COMMON, preview: 'message', read: toOptional, isOfTriage: false },
  /** Whether a triage follows the message. Without it, the next two texts are not used. */
  triage: { ...COMMON, read: toSwitch, preview: 'both', isOfTriage: false },
  /** The text to copy at the end of the message. */
  triageText: { ...COMMON, read: toText, preview: 'message', isOfTriage: true },
  /** The template of the reply after the triage. If it is empty, the server uses its own. */
  triageReply: { ...COMMON, read: toText, preview: 'reply', isOfTriage: true },
} satisfies { [name: string]: Setting<unknown> };

type Settings = typeof RULE_SETTINGS;

/** The settings that ReportPortal stores in a rule. The server has a default for an absent one. */
export type RuleDetails = {
  [Name in keyof Settings]?: NonNullable<ReturnType<Settings[Name]['read']>>;
};

/** The defaults of the server. */
export type RuleDefaults = Pick<
  RuleDetails,
  {
    [Name in keyof Settings]: Settings[Name]['hasDefault'] extends true ? Name : never;
  }[keyof Settings]
>;

/**
 * A setting this page does not know, for example from a newer version. It is kept, and it is
 * treated as if everything depends on it.
 */
const UNKNOWN: Setting<unknown> = {
  read: (value) => value,
  preview: 'both',
  tellsApart: 'always',
  isOfTriage: false,
  hasDefault: false,
};

/**
 * A Map, because a plain object also has names like "constructor", and a rule could have a setting
 * with such a name.
 */
const settings = new Map<string, Setting<unknown>>(Object.entries(RULE_SETTINGS));
const find = (name: string) => settings.get(name) || UNKNOWN;

/** Settings of the versions up to 1.0.8. The server does not read them any more. */
const FORMER = ['analysisQuietMinutes', 'analysisLimitMinutes'];

const pick = (
  details: RuleDetails,
  isPicked: (setting: Setting<unknown>, value: unknown) => boolean
): { [name: string]: unknown } =>
  Object.fromEntries(
    Object.entries(details).filter(
      ([name, value]) => value !== undefined && isPicked(find(name), value)
    )
  );

/** Whether the server has encrypted the value. */
export const isEncrypted = (value = '') => value.startsWith('enc:');

/**
 * Removes a setting named "__proto__". JSON can have it, but a spread would make it the prototype of
 * the copy. The page would then read, and send, a text that it does not show.
 */
export const dropPrototype = (details: RuleDetails): RuleDetails =>
  Object.fromEntries(Object.entries(details).filter(([name]) => name !== '__proto__'));

/**
 * Converts the settings of a saved rule for the form. The chat is always present, but it can be
 * empty. The next save removes the former settings from the rule.
 */
export const tidyDetails = (details: RuleDetails | null): RuleDetails => ({
  chatId: '',
  ...Object.fromEntries(
    Object.entries(details || {})
      .filter(([name]) => !FORMER.includes(name))
      .map(([name, value]) => [name, value === null ? undefined : find(name).read(value)])
      .filter(([, value]) => value !== undefined)
  ),
});

export const isAutomatic = ({ automatic }: RuleDetails) => automatic === true;

export const hasTriage = ({ triage }: RuleDetails) => triage === true;

export const hasPassedMessage = ({ passedTemplate }: RuleDetails) =>
  Boolean(passedTemplate?.trim());

/**
 * Leaves one message in the settings, as the server does for a launch. A message of its own about a
 * passed launch has no text to copy, because there is nothing to investigate.
 */
export const pickMessage = (details: RuleDetails, isPassed: boolean): RuleDetails => {
  const { passedTemplate, ...others } = details;
  return isPassed && hasPassedMessage(details)
    ? { ...others, messageTemplate: passedTemplate, triage: undefined }
    : others;
};

/** The settings to send with a request for a preview. */
export const getPreviewed = (details: RuleDetails, isReply: boolean): RuleDetails =>
  pick(details, ({ preview }) => preview === 'both' || preview === (isReply ? 'reply' : 'message'));

/**
 * Compares two rules and returns the settings that differ. Skips the settings of the triage if it
 * is off.
 */
const findDifferences = (one: RuleDetails, other: RuleDetails) => {
  const [first, second] = [one, other].map((details) =>
    pick(details, ({ isOfTriage }) => !isOfTriage || hasTriage(details))
  );
  return Object.keys({ ...first, ...second })
    .filter((name) => JSON.stringify(first[name]) !== JSON.stringify(second[name]))
    .map((name) => ({ setting: find(name), isInBoth: name in first && name in second }));
};

/** Whether two rules do the same. An empty value equals an absent one. */
export const areTwins = (one: RuleDetails, other: RuleDetails) => {
  const [first, second] = [one, other].map((details) => pick(details, (_, value) => value !== ''));
  return !findDifferences(first, second).some(
    ({ setting: { tellsApart }, isInBoth }) =>
      tellsApart === 'always' || (tellsApart === 'whenBothHaveIt' && isInBoth)
  );
};
