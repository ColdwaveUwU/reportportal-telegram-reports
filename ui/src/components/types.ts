import { RuleDefaults } from './rules/ruleSettings';
import { Launch } from './rules/types';

/** The values of a launch that a template can show, by key. */
export interface LaunchValues {
  [key: string]: string;
}

export interface Preview {
  message: string;
  length: number;
  /** The most characters a message may have. */
  limit: number;
  problems: string[];
  /** Why the message is shorter than its template: a long list was cut, for example. */
  notes: string[];
  /** Whether the launch meets the condition of the rule. */
  isDue: boolean;
  /** Why the condition is not understood. */
  conditionProblem: string;
  values: LaunchValues;
  /** The template the server uses when the rule has none. */
  defaultTemplate: string;
  /** The reply the server uses when the rule has none. */
  defaultReply: string;
  /** The settings the server used, with its defaults filled in. */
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

/** What ReportPortal passes to a plugin component. Only the parts this plugin uses are listed. */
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

/** ReportPortal and the open project. Almost every part of the page needs both. */
export interface Portal extends Pick<ExtensionProps, 'lib' | 'utils'> {
  project: string;
}
