export interface Attribute {
  key?: string | null;
  value: string;
}

/** What ReportPortal keeps for the plugin in a rule; the server has a default for what is absent. */
export interface RuleDetails {
  chatId?: string;
  apiKey?: string;
  messageTemplate?: string;
  /** True in a rule that reports finished launches by itself; without it a rule is sent only by hand. */
  automatic?: boolean;
  /** True in a rule whose message is followed by a triage; without it the two texts are of no use. */
  triage?: boolean;
  /** What the message ends with to be copied. */
  triageText?: string;
  /** The template of the reply that tells that the triage is done; the server has one for a rule without it. */
  triageReply?: string;
  /** Absent in a rule sent by a choice of ReportPortal, the sendCase. */
  condition?: string;
  /** Keys of attributes; one with a question mark at the end is preferred, not required. */
  comparedBy?: string[];
  analysisQuietMinutes?: number;
  analysisLimitMinutes?: number;
  /** The zone of the dates in the message: a name or an offset. */
  timeZone?: string;
  /** The language of the names of months and days. */
  language?: string;
  /** How a test looks in the list of new failures: HTML with {name} and {link}. */
  failureLine?: string;
  /** Any other fields of the method sendMessage of the Bot API. */
  telegramOptions?: { [name: string]: unknown };
}

/** What the server works by where a rule itself says nothing. */
export type RuleDefaults = Pick<
  RuleDetails,
  | 'comparedBy'
  | 'analysisQuietMinutes'
  | 'analysisLimitMinutes'
  | 'timeZone'
  | 'language'
  | 'failureLine'
>;

export interface Rule {
  /** Absent in a rule that is not saved yet. */
  id?: number;
  ruleName: string;
  type: string;
  enabled: boolean;
  sendCase: string;
  launchNames: string[];
  attributes: Attribute[];
  attributesOperator: string;
  ruleDetails: RuleDetails;
}

export interface Launch {
  id: number;
  name: string;
  number: number;
  attributes?: Attribute[];
}

/** The values a template can show for a launch, by their keys. */
export interface LaunchValues {
  [key: string]: string;
}

export interface Preview {
  message: string;
  length: number;
  /** The most characters a message may have. */
  limit: number;
  problems: string[];
  /** Why the message lacks a part of its template. */
  notes: string[];
  /** Whether the launch meets the condition of the rule. */
  isDue: boolean;
  /** Why the condition is not understood. */
  conditionProblem: string;
  values: LaunchValues;
  /** What a rule with an empty template sends. */
  defaultTemplate: string;
  /** The reply of a rule that has none of its own. */
  defaultReply: string;
  /** The settings the message is built with, the defaults of the server included. */
  settings: RuleDefaults;
}

export interface DefectTypes {
  [group: string]: { locator: string; longName: string }[];
}

export interface SendResult {
  sent: string[];
  failed: { [rule: string]: string };
}

export interface LaunchPage {
  content: Launch[];
  page: { number: number; totalPages: number };
}

interface RequestParams {
  method: string;
  data?: unknown;
}

/** The part of what ReportPortal passes to an extension that the plugin uses. */
export interface ExtensionProps {
  lib: {
    React: typeof import('react');
    useSelector: <T>(selector: (state: unknown) => T) => T;
    useDispatch: () => (action: unknown) => void;
    useIntl: () => {
      formatMessage: (message: { id: string; defaultMessage: string }) => string;
    };
  };
  selectors: {
    projectIdSelector: (state: unknown) => string;
    projectAttributesSelector: (state: unknown) => { [name: string]: string };
    activeProjectRoleSelector: (state: unknown) => string;
    isAdminSelector: (state: unknown) => boolean;
    defectTypesSelector: (state: unknown) => DefectTypes;
  };
  actions: { updateConfigurationAttributesAction: (project: unknown) => unknown };
  utils: {
    fetch: <T>(url: string, params?: RequestParams) => Promise<T>;
    URLS: {
      launches: (project: string) => string;
      launchesExistingNames: (project: string) => string;
      launchAttributeKeysSearch: (project: string) => (text: string) => string;
      launchAttributeValuesSearch: (project: string, key: string) => (text: string) => string;
      notification: (project: string) => string;
      notificationById: (project: string, id: number) => string;
      projectByName: (project: string) => string;
      pluginCommandCommon: (project: string, plugin: string, command: string) => string;
    };
  };
}
