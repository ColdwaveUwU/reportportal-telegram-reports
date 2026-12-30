import React from 'react';

import contract from '../../src/test/resources/contract.json';
import { RuleDetails } from '../src/components/rules/ruleSettings';
import { Launch, Rule } from '../src/components/rules/types';
import { DefectTypes, ExtensionProps, LaunchValues, Preview } from '../src/components/types';

const API = '/api/v1';
const COMMAND = /^\/api\/v1\/plugin\/([^/]+)\/([^/]+)\/common\/([^/]+)$/;

/**
 * Requests to unknown URLs. The page may hide such an error, so setup.ts checks this list after
 * every test.
 */
export const strayRequests: string[] = [];

/** The default message of the server. */
export const SERVER_TEMPLATE = '<b>LAUNCH FINISHED:</b>\n{name}\n';

export const SERVER_REPLY = 'Triage is done: {name}';

/** The defaults of the server. */
export const SERVER_DEFAULTS = {
  comparedBy: ['platform', 'version?'],
  analysisQuietMinutes: 4,
  analysisLimitMinutes: 40,
  timeZone: 'Europe/Moscow',
  language: 'en',
  failureLine: '• <a href="{link}">{name}</a>',
};

export const makeRule = (changes: Partial<Rule> & { details?: RuleDetails } = {}): Rule => {
  const { details, ...rule } = changes;
  return {
    id: 1,
    ruleName: 'Nightly',
    type: 'telegram',
    enabled: true,
    sendCase: 'always',
    launchNames: [],
    attributes: [],
    attributesOperator: 'AND',
    ruleDetails: {
      chatId: '-1001',
      apiKey: '1:token',
      messageTemplate: 'Hello',
      automatic: true,
      comparedBy: [],
      ...details,
    },
    ...rule,
  };
};

export const makeLaunch = (id: number, changes: Partial<Launch> = {}): Launch => ({
  id,
  name: 'Desktop Tests',
  number: id,
  attributes: [],
  ...changes,
});

export interface Request {
  method: string;
  url: string;
  data: any;
}

interface State {
  rules: Rule[];
  launches: Launch[];
  launchNames: string[];
  attributeKeys: string[];
  attributeValues: string[];
  switches: { [name: string]: string };
  role: string;
  isAdmin: boolean;
  project: string;
  values: LaunchValues;
  defectTypes: DefectTypes;
  /** Fields to replace in the answer to previewMessage. */
  preview: Partial<Preview>;
  pageSize: number;
  /** Whether the server cannot decrypt the chats, for example because the key has changed. */
  unreadable: boolean;
  /** Why Telegram refuses a rule that is not saved. Empty if it takes the message. */
  refusal: string;
  /** The real chats for encrypted values that do not contain them. */
  chats: { [encrypted: string]: string };
}

const copy = <T>(value: T): T => JSON.parse(JSON.stringify(value));

/** Adds the mark of an encrypted value. Unlike on the server, the value stays readable. */
export const encrypt = (value: unknown) =>
  String(value).startsWith(contract.encryptedMark) ? String(value) : contract.encryptedMark + value;

/** A fake ReportPortal with the plugin. It answers requests and records them. */
export const createReportPortal = (given: Partial<State> = {}) => {
  const state: State = {
    rules: [makeRule()],
    launches: [makeLaunch(35)],
    launchNames: ['Desktop Tests'],
    attributeKeys: [],
    attributeValues: [],
    switches: { 'notifications.enabled': 'true', 'notifications.telegram.enabled': 'true' },
    role: 'PROJECT_MANAGER',
    isAdmin: false,
    project: 'demo',
    values: { name: 'Desktop Tests' },
    defectTypes: {},
    preview: {},
    pageSize: 30,
    unreadable: false,
    refusal: '',
    chats: {},
    ...given,
  };
  const requests: Request[] = [];
  /** The actions sent to the ReportPortal store. */
  const dispatched: unknown[] = [];
  const held: { request: Request; release: () => void }[] = [];
  /** Tests set here which requests fail or wait. */
  const control = {
    fails: (request: Request): string => (request.url ? '' : ''),
    holds: (request: Request): boolean => !request.url,
  };

  const findLaunches = (query: URLSearchParams) => {
    const name = query.get('filter.eq.name');
    const all = query.get('filter.has.compositeAttribute')?.split(',') || [];
    const any = query.get('filter.any.compositeAttribute')?.split(',');
    const found = state.launches.filter((launch) => {
      const own = (launch.attributes || []).flatMap(({ key, value }) => [
        `${key || ''}:${value}`,
        value,
      ]);
      return (
        (!name || launch.name === name) &&
        all.every((text) => own.includes(text)) &&
        (!any || any.some((text) => own.includes(text)))
      );
    });
    const page = Number(query.get('page.page'));
    return {
      content: found.slice((page - 1) * state.pageSize, page * state.pageSize),
      page: { number: page, totalPages: Math.ceil(found.length / state.pageSize) },
    };
  };

  const fill = (data: any) => {
    const launch = state.launches.find(({ id }) => String(id) === data.launchId);
    const ownText = launch?.status === 'PASSED' && data.passedTemplate;
    const text = data.reply
      ? (data.triage && data.triageReply) || 'Default reply'
      : ownText || data.messageTemplate || 'Default message';
    const copied = !data.reply && !ownText && data.triage && data.triageText;
    return `${text} / launch ${data.launchId}${copied ? `\n\n<code>${copied}</code>` : ''}`;
  };

  const preview = (data: any): Preview => ({
    message: fill(data),
    length: 20,
    limit: 5000,
    problems: [],
    notes: [],
    isDue: true,
    conditionProblem: String(data.condition || '').includes('broken') ? 'broken is unknown' : '',
    values: state.values,
    defaultTemplate: SERVER_TEMPLATE,
    defaultReply: SERVER_REPLY,
    settings: Object.fromEntries(
      Object.entries(SERVER_DEFAULTS).map(([name, value]) => [name, data[name] ?? value])
    ),
    ...state.preview,
  });

  const answerCommand = (command: string, data: any): unknown => {
    switch (command) {
      case 'previewMessage':
        return preview(data);
      case 'hideSecrets':
        return Object.fromEntries(
          Object.entries<string>(data).map(([name, value]) => [name, encrypt(value)])
        );
      case 'showChats':
        return {
          chats: Object.fromEntries(
            data.chatIds.map((chat: string) => [
              chat,
              state.unreadable
                ? ''
                : state.chats[chat] || chat.slice(contract.encryptedMark.length),
            ])
          ),
        };
      case 'sendReport':
      case 'sendReply':
        if (data.draft) {
          return state.refusal
            ? { sent: [], failed: { [data.draft.ruleName]: state.refusal } }
            : { sent: [data.draft.ruleName], failed: {} };
        }
        return {
          sent: state.rules
            .filter(({ id }) => String(id) === data.ruleId)
            .map(({ ruleName }) => ruleName),
          failed: {},
        };
      default:
        throw new Error(`The plugin has no command ${command}`);
    }
  };

  /**
   * Turns a request into a route like "get launch/names". Throws an error for a URL that
   * ReportPortal does not have.
   */
  const findRoute = ({ method, url }: Request) => {
    const { pathname } = new URL(url, 'http://localhost');
    const [, project, plugin, command] = COMMAND.exec(pathname) || [];
    if (command && project === state.project && plugin === contract.plugin) {
      return `${method} plugin/${command}`;
    }
    const start = `${API}/${state.project}/`;
    if (command || !pathname.startsWith(start)) {
      throw new Error(`There is no address ${url}`);
    }
    return `${method} ${pathname.slice(start.length)}`;
  };

  const answer = (route: string, { url, data }: Request): unknown => {
    const { searchParams } = new URL(url, 'http://localhost');
    const [, deleted] = /^delete settings\/notification\/(\d+)$/.exec(route) || [];
    if (deleted) {
      state.rules = state.rules.filter(({ id }) => id !== Number(deleted));
      return {};
    }
    if (route.startsWith('put plugin/')) {
      return answerCommand(route.slice('put plugin/'.length), data);
    }
    switch (route) {
      case 'get settings/notification':
        return state.rules;
      case 'put settings/notification':
        state.rules = state.rules.map((rule) => (rule.id === data.id ? data : rule));
        return { message: 'Notification rule was updated successfully.' };
      case 'post settings/notification': {
        const id = state.rules.length + 100;
        state.rules = [...state.rules, { ...data, id }];
        return { id };
      }
      case 'get launch':
        return findLaunches(searchParams);
      case 'get launch/names':
        return state.launchNames;
      case 'get launch/attribute/keys':
        return state.attributeKeys.filter((key) =>
          key.includes(searchParams.get('filter.cnt.attributeKey') as string)
        );
      case 'get launch/attribute/values':
        return state.attributeValues;
      case 'put project':
        return {};
      default:
        throw new Error(`ReportPortal does not answer to "${route}"`);
    }
  };

  const guard = <Answer>(ask: () => Answer) => {
    try {
      return ask();
    } catch (reason) {
      strayRequests.push((reason as Error).message);
      throw reason;
    }
  };

  const fetch = async (url: string, params?: { method: string; data?: unknown }): Promise<any> => {
    const request = { method: params?.method || 'get', url, data: copy(params?.data ?? null) };
    requests.push(request);
    /**
     * The route is found before the wait, because a test may switch to another project meanwhile.
     */
    const route = guard(() => findRoute(request));
    if (control.holds(request)) {
      await new Promise<void>((release) => {
        held.push({ request, release });
      });
    }
    const failure = control.fails(request);
    if (failure) {
      throw new Error(failure);
    }
    return copy(guard(() => answer(route, request)));
  };

  const props: ExtensionProps = {
    lib: {
      React,
      useSelector: (selector) => selector(state),
      useDispatch: () => (action) => dispatched.push(action),
      useIntl: () => ({ formatMessage: ({ defaultMessage }) => defaultMessage }),
    },
    selectors: {
      projectIdSelector: () => state.project,
      projectAttributesSelector: () => state.switches,
      activeProjectRoleSelector: () => state.role,
      isAdminSelector: () => state.isAdmin,
      defectTypesSelector: () => state.defectTypes,
    },
    actions: {
      /** The real action reads the change in the same way. */
      updateConfigurationAttributesAction: (project) => ({
        type: 'updateConfigurationAttributes',
        payload: (project as { configuration: { attributes: unknown } }).configuration.attributes,
      }),
    },
    utils: {
      fetch,
      URLS: {
        launches: (project) => `${API}/${project}/launch?ids=`,
        launchesExistingNames: (project) => `${API}/${project}/launch/names`,
        launchAttributeKeysSearch: (project) => (text) =>
          `${API}/${project}/launch/attribute/keys?filter.cnt.attributeKey=${text}`,
        launchAttributeValuesSearch: (project, key) => (text) =>
          `${API}/${project}/launch/attribute/values?${
            key ? `filter.eq.attributeKey=${key}&` : ''
          }filter.cnt.attributeValue=${text}`,
        notification: (project) => `${API}/${project}/settings/notification`,
        notificationById: (project, id) => `${API}/${project}/settings/notification/${id}`,
        projectByName: (project) => `${API}/${project}/project`,
        pluginCommandCommon: (project, plugin, command) =>
          `${API}/plugin/${project}/${plugin}/common/${command}`,
      },
    },
  };

  return {
    state,
    props,
    requests,
    dispatched,
    control,
    /** Continues the waiting requests. */
    release: () => held.splice(0).forEach(({ release }) => release()),
    held,
    /** Returns the bodies of the requests whose URL has this ending. */
    getSent: (method: string, end: string) =>
      requests
        .filter((request) => request.method === method && request.url.endsWith(end))
        .map(({ data }) => data),
  };
};
