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
  /**
   * Whether the server takes the setting from the saved rule when a message is sent by hand. If so,
   * the user must save a change before sending.
   */
  isSavedFirst: boolean;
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

const toText = (value: unknown) => String(value);
const toCondition = (value: unknown) => (String(value).trim() ? String(value) : undefined);
const toSwitch = (value: unknown): boolean | undefined =>
  String(value).trim() === 'true' || undefined;
const toKeys = (value: unknown) => (Array.isArray(value) ? value.map(String) : undefined);
const toMinutes = (value: unknown) =>
  String(value).trim() && Number.isFinite(Number(value)) ? Number(value) : undefined;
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
  isSavedFirst: true,
  tellsApart: 'always',
  hasDefault: false,
} as const;

/**
 * The settings with a default on the server. They go to both previews, and the answer has the
 * defaults.
 */
const DEFAULTED = { ...COMMON, preview: 'both', hasDefault: true } as const;

/** The settings that decide when a rule sends by itself. They do not affect sending by hand. */
const WHEN_TO_SEND = { ...COMMON, isSavedFirst: false } as const;

/** The texts that are sent as the user typed them, without saving the rule first. */
const SENT_AS_TYPED = { ...COMMON, preview: 'message', isSavedFirst: false } as const;

/**
 * All settings of a rule. The types RuleDetails and RuleDefaults come from this table. It also
 * decides what the previews contain, when a message can be sent and which rules are twins. To add a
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
  automatic: { ...WHEN_TO_SEND, read: toSwitch, tellsApart: 'never', isOfTriage: false },
  /**
   * The own condition of the user. If it is absent, sendCase decides. The preview tells whether the
   * launch meets it.
   */
  condition: { ...WHEN_TO_SEND, read: toCondition, preview: 'message', isOfTriage: false },
  /** How long the server waits for the auto-analysis. Sending by hand does not wait. */
  analysisQuietMinutes: { ...DEFAULTED, read: toMinutes, isSavedFirst: false, isOfTriage: false },
  analysisLimitMinutes: { ...DEFAULTED, read: toMinutes, isSavedFirst: false, isOfTriage: false },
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
  messageTemplate: { ...SENT_AS_TYPED, read: toText, isOfTriage: false },
  /** Whether a triage follows the message. Without it, the next two texts are not used. */
  triage: { ...COMMON, read: toSwitch, preview: 'both', isOfTriage: false },
  /**
   * The text to copy at the end of the message. A request to send cannot carry it, so the user must
   * save it first.
   */
  triageText: { ...COMMON, read: toText, preview: 'message', isOfTriage: true },
  /** The template of the reply after the triage. If it is empty, the server uses its own. */
  triageReply: { ...SENT_AS_TYPED, read: toText, preview: 'reply', isOfTriage: true },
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
  isSavedFirst: true,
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
 * Converts the settings of a saved rule for the form. The chat is always present, but it can be
 * empty.
 */
export const tidyDetails = (details: RuleDetails | null): RuleDetails => ({
  chatId: '',
  ...Object.fromEntries(
    Object.entries(details || {})
      .map(([name, value]) => [name, value === null ? undefined : find(name).read(value)])
      .filter(([, value]) => value !== undefined)
  ),
});

export const isAutomatic = ({ automatic }: RuleDetails) => automatic === true;

export const hasTriage = ({ triage }: RuleDetails) => triage === true;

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

/**
 * Whether sending by hand gives the same result as for the saved rule. The template and the reply
 * may differ, because the request carries them.
 */
export const isSentAlike = (details: RuleDetails, saved: RuleDetails) =>
  !findDifferences(details, saved).some(({ setting }) => setting.isSavedFirst);

/** Whether two rules do the same. An empty value equals an absent one. */
export const areTwins = (one: RuleDetails, other: RuleDetails) => {
  const [first, second] = [one, other].map((details) => pick(details, (_, value) => value !== ''));
  return !findDifferences(first, second).some(
    ({ setting: { tellsApart }, isInBoth }) =>
      tellsApart === 'always' || (tellsApart === 'whenBothHaveIt' && isInBoth)
  );
};
