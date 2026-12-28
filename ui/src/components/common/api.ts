import { findRule } from '../settings/rules';
import { ExtensionProps, Preview, Rule, RuleDetails, SendResult } from './types';
import { getLaunchLink } from './utils';

type Utils = ExtensionProps['utils'];

const TEXTS = ['apiKey', 'messageTemplate', 'condition', 'timeZone', 'language', 'failureLine'];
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

/**
 * Switches a rule on or off and changes nothing else in it: the rule is read anew, since it may have been edited after
 * the list was opened. Returns the rules as they are then.
 */
export const switchRule = async (
  { fetch, URLS }: Utils,
  project: string,
  id: number | undefined,
  enabled: boolean
) => {
  const rules = await fetch<Rule[]>(URLS.notification(project));
  const rule = findRule(rules, id);
  const switched = { ...rule, enabled };
  await fetch(URLS.notification(project), { method: 'put', data: switched });
  return tidyRules(rules.map((item) => (item === rule ? switched : item)));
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

/** Sends the report of a launch to the chat of a rule. The text is a template; the rule's own is used without it. */
export const sendReport = async (
  { fetch, URLS }: Utils,
  project: string,
  launchId: string,
  ruleId: string,
  text: string
) => {
  const { sent, failed } = await fetch<SendResult>(
    URLS.pluginCommandCommon(project, 'telegram', 'sendReport'),
    {
      method: 'put',
      data: { launchId, ruleId, text, launchLink: getLaunchLink(project, launchId) },
    }
  );
  const reasons = Object.entries(failed).map(([rule, reason]) => `${rule}: ${reason}`);
  if (reasons.length) {
    throw new Error(`Not sent. ${reasons.join('; ')}`);
  }
  return `Sent to the chat of the rule "${sent.join(', ')}"`;
};
