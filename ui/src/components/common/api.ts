import { findRule } from '../settings/rules';
import { ExtensionProps, Preview, Rule, RuleDetails, SendResult } from './types';
import { getLaunchLink, isHidden } from './utils';

type Utils = ExtensionProps['utils'];
type Secrets = Pick<RuleDetails, 'apiKey' | 'chatId'>;

const TEXTS = [
  'apiKey',
  'messageTemplate',
  'condition',
  'timeZone',
  'language',
  'failureLine',
  'triageText',
  'triageReply',
];
const SWITCHES = ['automatic', 'triage'];
const MINUTES = ['analysisQuietMinutes', 'analysisLimitMinutes'];

/** Brings a setting to the type the form works with; nothing when the server takes its default for such a value. */
const tidyDetail = (name: string, value: unknown): unknown => {
  if (value === null) {
    return undefined;
  }
  if (TEXTS.includes(name)) {
    return name !== 'condition' || String(value).trim() ? String(value) : undefined;
  }
  if (MINUTES.includes(name)) {
    return String(value).trim() && Number.isFinite(Number(value)) ? Number(value) : undefined;
  }
  if (SWITCHES.includes(name)) {
    return String(value).trim() === 'true' || undefined;
  }
  if (name === 'comparedBy') {
    return Array.isArray(value) ? value.map(String) : undefined;
  }
  if (name === 'telegramOptions') {
    return typeof value === 'object' && !Array.isArray(value) ? value : undefined;
  }
  return value;
};

/** ReportPortal checks no types in the details, so a rule saved by something else than the form may have any. */
const tidyDetails = (details: RuleDetails | null): RuleDetails => ({
  ...Object.fromEntries(
    Object.entries(details || {})
      .map(([name, value]) => [name, tidyDetail(name, value)])
      .filter(([, value]) => value !== undefined)
  ),
  chatId: String(details?.chatId ?? ''),
});

/** The server gives the rules in no order, and one that has been changed moves: here they go as they were created. */
const tidyRules = (rules: Rule[]) =>
  rules
    .filter(({ type }) => type === 'telegram')
    .sort((one, other) => Number(one.id) - Number(other.id))
    .map((rule) => ({
      ...rule,
      launchNames: rule.launchNames || [],
      attributes: rule.attributes || [],
      ruleDetails: tidyDetails(rule.ruleDetails),
    }));

export const fetchRules = ({ fetch, URLS }: Utils, project: string) =>
  fetch<Rule[]>(URLS.notification(project)).then(tidyRules);

/** Puts the chats themselves in the rules; only for those who may change them. A chat that cannot be read is empty. */
export const showChats = async ({ fetch, URLS }: Utils, project: string, rules: Rule[]) => {
  const chatIds = rules.map(({ ruleDetails }) => ruleDetails.chatId || '').filter(isHidden);
  if (!chatIds.length) {
    return rules;
  }
  const { chats } = await fetch<{ chats: { [hidden: string]: string } }>(
    URLS.pluginCommandCommon(project, 'telegram', 'showChats'),
    { method: 'put', data: { chatIds } }
  );
  return rules.map((rule) => {
    const { chatId = '' } = rule.ruleDetails;
    return isHidden(chatId)
      ? { ...rule, ruleDetails: { ...rule.ruleDetails, chatId: chats[chatId] || '' } }
      : rule;
  });
};

/** Gives a rule these secrets encrypted, which has to be done before ReportPortal gets it. */
const hide = async ({ fetch, URLS }: Utils, project: string, rule: Rule, secrets: Secrets) => ({
  ...rule,
  ruleDetails: {
    ...rule.ruleDetails,
    ...(await fetch<Secrets>(URLS.pluginCommandCommon(project, 'telegram', 'hideSecrets'), {
      method: 'put',
      data: secrets,
    })),
  },
});

/** Encrypts the bot token and the chat of a rule; the server refuses one that is encrypted and cannot be read. */
export const hideSecrets = (utils: Utils, project: string, rule: Rule) => {
  const { apiKey, chatId } = rule.ruleDetails;
  return hide(utils, project, rule, { apiKey, chatId });
};

/** A rule made through the API may have them as plain text, and of any type. */
const findPlainSecrets = (details: RuleDetails | null): Secrets =>
  Object.fromEntries(
    Object.entries({ apiKey: details?.apiKey, chatId: details?.chatId }).filter(
      ([, value]) => value && !isHidden(String(value).trim())
    )
  );

/**
 * Makes one change in a rule and keeps the rest of it: the rule is read anew, since it may have been edited after the
 * list was opened. Returns the rules as they are then.
 */
export const changeRule = async (
  utils: Utils,
  project: string,
  id: number | undefined,
  change: (rule: Rule) => Rule
) => {
  const { fetch, URLS } = utils;
  const rules = await fetch<Rule[]>(URLS.notification(project));
  const rule = findRule(rules, id);
  const plain = findPlainSecrets(rule.ruleDetails);
  const changed = Object.keys(plain).length
    ? await hide(utils, project, change(rule), plain)
    : change(rule);
  await fetch(URLS.notification(project), { method: 'put', data: changed });
  return tidyRules(rules.map((item) => (item === rule ? changed : item)));
};

/** The addresses of the search are built by ReportPortal, which puts the text there as it is. */
export const findAttributeKeys = ({ fetch, URLS }: Utils, project: string, text: string) =>
  fetch<string[]>(URLS.launchAttributeKeysSearch(project)(encodeURIComponent(text)));

export const findAttributeValues = (
  { fetch, URLS }: Utils,
  project: string,
  key: string,
  text: string
) =>
  fetch<string[]>(
    URLS.launchAttributeValuesSearch(project, encodeURIComponent(key))(encodeURIComponent(text))
  );

/** Tells why a condition is not understood; nothing when it is. */
export const checkCondition = ({ fetch, URLS }: Utils, project: string, condition: string) =>
  fetch<Preview>(URLS.pluginCommandCommon(project, 'telegram', 'previewMessage'), {
    method: 'put',
    data: { condition },
  }).then(({ conditionProblem }) => conditionProblem);

/** What is sent about a launch: the message by a template, or the reply by a text. That of the rule is used without them. */
type Report = { template: string } | { text: string };

/** Sends the report of a launch to the chat of a rule, or the reply that its triage is done. */
export const sendReport = async (
  { fetch, URLS }: Utils,
  project: string,
  launchId: string,
  ruleId: string,
  report: Report
) => {
  const { sent, failed } = await fetch<SendResult>(
    URLS.pluginCommandCommon(project, 'telegram', 'text' in report ? 'sendReply' : 'sendReport'),
    {
      method: 'put',
      data: { launchId, ruleId, ...report, launchLink: getLaunchLink(project, launchId) },
    }
  );
  const reasons = Object.entries(failed).map(([rule, reason]) => `${rule}: ${reason}`);
  if (reasons.length) {
    throw new Error(`Not sent. ${reasons.join('; ')}`);
  }
  return `Sent to the chat of the rule "${sent.join(', ')}"`;
};
