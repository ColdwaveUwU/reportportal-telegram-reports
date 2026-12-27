export interface Attribute {
  key?: string | null;
  value: string;
}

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
  ruleDetails: { chatId?: string; apiKey?: string; messageTemplate?: string };
}

export interface Launch {
  id: number;
  name: string;
  number: number;
  attributes?: Attribute[];
}

export interface Preview {
  message: string;
  length: number;
  problems: string[];
  /** Why the message lacks a part of its template. */
  notes: string[];
}

export interface SendResult {
  sent: string[];
  failed: { [rule: string]: string };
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
  };
  selectors: {
    projectIdSelector: (state: unknown) => string;
    projectAttributesSelector: (state: unknown) => { [name: string]: string };
    activeProjectRoleSelector: (state: unknown) => string;
    userAccountRoleSelector: (state: unknown) => string;
  };
  actions: { updateConfigurationAttributesAction: (project: unknown) => unknown };
  utils: {
    fetch: <T>(url: string, params?: RequestParams) => Promise<T>;
    URLS: {
      launches: (project: string) => string;
      launchesExistingNames: (project: string) => string;
      notification: (project: string) => string;
      notificationById: (project: string, id: number) => string;
      projectByName: (project: string) => string;
      pluginCommandCommon: (project: string, plugin: string, command: string) => string;
    };
  };
}
