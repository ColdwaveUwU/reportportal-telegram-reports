import { PLUGIN } from '../rules/plugin';
import { findRule } from '../rules/rule';
import {
  dropPrototype,
  getPreviewed,
  isEncrypted,
  RuleDetails,
  tidyDetails,
  toText,
} from '../rules/ruleSettings';
import { Rule } from '../rules/types';
import { LaunchPage, Portal, Preview, SendResult } from '../types';
import { getLaunchLink } from '../utils';

/** All requests of the page are in this file. Nothing else calls "fetch" or builds a URL. */

/** The commands of the plugin that the page runs. The tests compare them with contract.json. */
export const COMMANDS = [
  'previewMessage',
  'sendReport',
  'sendReply',
  'hideSecrets',
  'showChats',
] as const;
type Command = (typeof COMMANDS)[number];

/** What a request needs: the HTTP client of ReportPortal and the project. */
type Server = Pick<Portal, 'utils' | 'project'>;
type Secrets = Pick<RuleDetails, 'apiKey' | 'chatId'>;

const LAUNCHES_QUERY =
  'page.size=30&page.sort=startTime%2Cnumber%2CDESC&filter.ne.status=IN_PROGRESS';

const runCommand = <Answer>(
  { utils: { fetch, URLS }, project }: Server,
  command: Command,
  data: unknown
) => fetch<Answer>(URLS.pluginCommandCommon(project, PLUGIN, command), { method: 'put', data });

/**
 * Keeps only the Telegram rules and sorts them by id. The server returns rules in any order, and a
 * saved rule changes its place.
 */
const tidyRules = (rules: Rule[]) =>
  rules
    .filter(({ type }) => type === PLUGIN)
    .sort((one, other) => Number(one.id) - Number(other.id))
    .map((rule) => ({
      ...rule,
      launchNames: rule.launchNames || [],
      attributes: rule.attributes || [],
      ruleDetails: tidyDetails(rule.ruleDetails),
    }));

/** The rules as they are saved. The page gets saved settings only here. */
const readRules = async ({ utils: { fetch, URLS }, project }: Server) =>
  (await fetch<Rule[]>(URLS.notification(project))).map((rule) => ({
    ...rule,
    ruleDetails: rule.ruleDetails && dropPrototype(rule.ruleDetails),
  }));

export const fetchRules = (server: Server) => readRules(server).then(tidyRules);

/** Creates or updates a rule and returns its id. The secrets must be encrypted already. */
export const writeRule = async ({ utils: { fetch, URLS }, project }: Server, rule: Rule) => {
  const answer = await fetch<{ id?: number } | null>(URLS.notification(project), {
    method: rule.id ? 'put' : 'post',
    data: rule,
  });
  return rule.id || answer?.id;
};

export const removeRule = ({ utils: { fetch, URLS }, project }: Server, id: number) =>
  fetch(URLS.notificationById(project, id), { method: 'delete' });

/**
 * Replaces the encrypted chats of the rules with the real ones. Only users who may edit rules can
 * do this. If the server cannot decrypt a chat, it becomes empty.
 */
export const showChats = async (server: Server, rules: Rule[]) => {
  const chatIds = rules.map(({ ruleDetails }) => ruleDetails.chatId || '').filter(isEncrypted);
  if (!chatIds.length) {
    return rules;
  }
  const { chats } = await runCommand<{ chats: { [encrypted: string]: string } }>(
    server,
    'showChats',
    {
      chatIds,
    }
  );
  return rules.map((rule) => {
    const { chatId = '' } = rule.ruleDetails;
    return isEncrypted(chatId)
      ? { ...rule, ruleDetails: { ...rule.ruleDetails, chatId: chats[chatId] || '' } }
      : rule;
  });
};

/**
 * Replaces the given secrets of a rule with encrypted ones. This must happen before the rule is
 * sent to ReportPortal, which shows rules to every user of the project.
 */
const encrypt = async (server: Server, rule: Rule, secrets: Secrets) => ({
  ...rule,
  ruleDetails: {
    ...rule.ruleDetails,
    ...(await runCommand<Secrets>(server, 'hideSecrets', secrets)),
  },
});

/**
 * Encrypts the bot token and the chat of a rule. Values that are already encrypted stay valid. The
 * server refuses an encrypted value that it cannot decrypt.
 */
export const hideSecrets = (server: Server, rule: Rule) => {
  const { apiKey, chatId } = rule.ruleDetails;
  return encrypt(server, rule, { apiKey, chatId });
};

/**
 * The secrets that are still plain text. A rule created through the API may have them, and their
 * type can be wrong too.
 */
const findPlainSecrets = (details: RuleDetails | null): Secrets =>
  Object.fromEntries(
    Object.entries({ apiKey: details?.apiKey, chatId: details?.chatId }).filter(([, value]) => {
      const text = value && toText(value);
      return text && !isEncrypted(text.trim());
    })
  );

/**
 * Changes one thing in a rule and returns all the rules. The rule is loaded again first: a
 * colleague may have edited it after the list was loaded.
 */
export const changeRule = async (
  server: Server,
  id: number | undefined,
  change: (rule: Rule) => Rule
) => {
  const rules = await readRules(server);
  const rule = findRule(rules, id);
  const plain = findPlainSecrets(rule.ruleDetails);
  const changed = Object.keys(plain).length
    ? await encrypt(server, change(rule), plain)
    : change(rule);
  await writeRule(server, changed);
  return tidyRules(rules.map((item) => (item === rule ? changed : item)));
};

/**
 * Changes the notification switches of the project. Returns the change in the form that the
 * ReportPortal store expects.
 */
export const writeSwitches = async (
  { utils: { fetch, URLS }, project }: Server,
  attributes: { [name: string]: string }
) => {
  const changes = { configuration: { attributes } };
  await fetch(URLS.projectByName(project), { method: 'put', data: changes });
  return changes;
};

export const fetchLaunchNames = ({ utils: { fetch, URLS }, project }: Server) =>
  fetch<string[]>(URLS.launchesExistingNames(project));

/**
 * Loads one page of finished launches, the newest first. The filter is either empty or starts with
 * "&".
 */
export const fetchLaunches = (
  { utils: { fetch, URLS }, project }: Server,
  filter: string,
  page: number
) =>
  fetch<LaunchPage>(
    `${URLS.launches(project).split('?')[0]}?page.page=${page}&${LAUNCHES_QUERY}${filter}`
  );

/** ReportPortal builds these URLs and does not encode the text, so it is encoded here. */
export const findAttributeKeys = ({ utils: { fetch, URLS }, project }: Server, text: string) =>
  fetch<string[]>(URLS.launchAttributeKeysSearch(project)(encodeURIComponent(text)));

export const findAttributeValues = (
  { utils: { fetch, URLS }, project }: Server,
  key: string,
  text: string
) =>
  fetch<string[]>(
    URLS.launchAttributeValuesSearch(project, encodeURIComponent(key))(encodeURIComponent(text))
  );

/**
 * Asks the server for the message of a rule, or for its reply. Without a launch, the server only
 * checks the settings.
 */
export const fetchPreview = (
  server: Server,
  launchId: string,
  details: RuleDetails,
  isReply: boolean
) =>
  runCommand<Preview>(server, 'previewMessage', {
    ...getPreviewed(details, isReply),
    ...(isReply && { reply: true }),
    launchId,
    launchLink: getLaunchLink(server.project, launchId),
  });

/** Returns why a condition is not understood, or an empty string. */
export const checkCondition = (server: Server, condition: string) =>
  runCommand<Preview>(server, 'previewMessage', { condition }).then(
    ({ conditionProblem }) => conditionProblem
  );

/**
 * A message has a template, a reply has a text. If it is empty, the server uses the one saved in
 * the rule.
 */
type Report = { template?: string } | { text: string };

const send = async (server: Server, command: Command, launchId: string, data: object) => {
  const { sent, failed } = await runCommand<SendResult>(server, command, {
    launchId,
    ...data,
    launchLink: getLaunchLink(server.project, launchId),
  });
  /** A rule that is not saved may have no name yet. */
  const reasons = Object.entries(failed).map(([rule, reason]) =>
    rule ? `${rule}: ${reason}` : reason
  );
  if (reasons.length) {
    throw new Error(`Not sent. ${reasons.join('; ')}`);
  }
  return sent.join(', ');
};

/** Sends the message about a launch, or the reply after the triage, to the chat of a rule. */
export const sendReport = async (
  server: Server,
  launchId: string,
  ruleId: string,
  report: Report
) => {
  const command = 'text' in report ? 'sendReply' : 'sendReport';
  return `Sent to the chat of the rule "${await send(server, command, launchId, {
    ruleId,
    ...report,
  })}"`;
};

/**
 * Tries a rule that is not saved. The rule in ReportPortal does not change. An older version of the
 * plugin does not know drafts and would send by the saved rules. The id that no rule has makes it
 * refuse.
 */
export const sendDraft = async (
  server: Server,
  launchId: string,
  { ruleName, ruleDetails }: Pick<Rule, 'ruleName' | 'ruleDetails'>,
  isReply: boolean
) => {
  await send(server, isReply ? 'sendReply' : 'sendReport', launchId, {
    ruleId: 'draft',
    draft: { ruleName, ruleDetails },
  });
  return 'Sent to the chat as a test.';
};
