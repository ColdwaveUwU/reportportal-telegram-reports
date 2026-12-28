import React from 'react';

import {
  DefectTypes,
  ExtensionProps,
  Launch,
  LaunchValues,
  Rule,
  RuleDetails,
} from '../src/components/common/types';

const API = '/api/v1';

/** What the server sends by an empty template. */
export const SERVER_TEMPLATE = '<b>LAUNCH FINISHED:</b>\n{name}\n';

export const SERVER_REPLY = 'Triage is done: {name}';

/** What the server takes for a rule that says nothing. */
export const SERVER_DEFAULTS = {
  comparedBy: ['platform', 'version?'],
  analysisQuietMinutes: 4,
  analysisLimitMinutes: 40,
  timeZone: 'UTC',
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
  pageSize: number;
  /** Whether the rules were encrypted by another key. */
  unreadable: boolean;
  /** Chats that cannot be told by what they are encrypted to. */
  chats: { [hidden: string]: string };
}

const copy = <T>(value: T): T => JSON.parse(JSON.stringify(value));

/** Marks a value as the server does with an encrypted one; here it can still be read. */
export const hide = (value: unknown) =>
  String(value).startsWith('enc:') ? String(value) : `enc:${value}`;

/** Answers as ReportPortal and the server of the plugin do, and keeps what it was asked for. */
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
    pageSize: 30,
    unreadable: false,
    chats: {},
    ...given,
  };
  const requests: Request[] = [];
  const held: { request: Request; release: () => void }[] = [];
  /** Tests put here what has to fail or to wait. */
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
    const text = data.reply
      ? (data.triage && data.triageReply) || 'Default reply'
      : data.messageTemplate || 'Default message';
    const copied = !data.reply && data.triage && data.triageText;
    return `${text} / launch ${data.launchId}${copied ? `\n\n<code>${copied}</code>` : ''}`;
  };

  const preview = (data: any) => ({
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
  });

  const answer = ({ method, url, data }: Request): unknown => {
    const { pathname, searchParams } = new URL(url, 'http://localhost');
    const path = pathname.slice(`${API}/${state.project}/`.length);
    if (path === 'settings/notification' && method === 'get') {
      return state.rules;
    }
    if (path === 'settings/notification') {
      state.rules =
        method === 'put'
          ? state.rules.map((rule) => (rule.id === data.id ? data : rule))
          : [...state.rules, { ...data, id: state.rules.length + 100 }];
      return {};
    }
    if (path.startsWith('settings/notification/')) {
      state.rules = state.rules.filter(({ id }) => id !== Number(path.split('/')[2]));
      return {};
    }
    switch (path) {
      case 'launch':
        return findLaunches(searchParams);
      case 'launch/names':
        return state.launchNames;
      case 'launch/attribute/keys':
        return state.attributeKeys.filter((key) =>
          key.includes(searchParams.get('filter.cnt.attributeKey') as string)
        );
      case 'launch/attribute/values':
        return state.attributeValues;
      case 'previewMessage':
        return preview(data);
      case 'hideSecrets':
        return Object.fromEntries(
          Object.entries<string>(data).map(([name, value]) => [name, hide(value)])
        );
      case 'showChats':
        return {
          chats: Object.fromEntries(
            data.chatIds.map((chat: string) => [
              chat,
              state.unreadable ? '' : state.chats[chat] || chat.slice(4),
            ])
          ),
        };
      case 'sendReport':
      case 'sendReply':
        return {
          sent: state.rules
            .filter(({ id }) => String(id) === data.ruleId)
            .map(({ ruleName }) => ruleName),
          failed: {},
        };
      default:
        return {};
    }
  };

  const fetch = async (url: string, params?: { method: string; data?: unknown }): Promise<any> => {
    const request = { method: params?.method || 'get', url, data: copy(params?.data ?? null) };
    requests.push(request);
    if (control.holds(request)) {
      await new Promise<void>((release) => {
        held.push({ request, release });
      });
    }
    const failure = control.fails(request);
    if (failure) {
      throw new Error(failure);
    }
    return copy(answer(request));
  };

  const props: ExtensionProps = {
    lib: {
      React,
      useSelector: (selector) => selector(state),
      useDispatch: () => () => {},
      useIntl: () => ({ formatMessage: ({ defaultMessage }) => defaultMessage }),
    },
    selectors: {
      projectIdSelector: () => state.project,
      projectAttributesSelector: () => state.switches,
      activeProjectRoleSelector: () => state.role,
      isAdminSelector: () => state.isAdmin,
      defectTypesSelector: () => state.defectTypes,
    },
    actions: { updateConfigurationAttributesAction: () => ({}) },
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
        pluginCommandCommon: (project, plugin, command) => `${API}/${project}/${command}`,
      },
    },
  };

  return {
    state,
    props,
    requests,
    control,
    /** Lets the waiting requests go on. */
    release: () => held.splice(0).forEach(({ release }) => release()),
    held,
    /** The bodies of the requests to an address that ends so. */
    getSent: (method: string, end: string) =>
      requests
        .filter((request) => request.method === method && request.url.endsWith(end))
        .map(({ data }) => data),
  };
};
