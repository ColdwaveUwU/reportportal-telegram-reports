import { ExtensionProps, Preview, Rule, RuleDetails, SendResult } from './types';
import { getLaunchLink } from './utils';

type Utils = ExtensionProps['utils'];

/** A rule may be saved by something else than the form: with nulls, a cleared condition, or a number for the chat. */
const tidyDetails = (details: RuleDetails | null): RuleDetails => ({
  ...Object.fromEntries(
    Object.entries(details || {}).filter(
      ([name, value]) => value !== null && (name !== 'condition' || String(value).trim())
    )
  ),
  chatId: String(details?.chatId ?? ''),
});

export const fetchRules = ({ fetch, URLS }: Utils, project: string) =>
  fetch<Rule[]>(URLS.notification(project)).then((rules) =>
    rules
      .filter(({ type }) => type === 'telegram')
      .map((rule) => ({
        ...rule,
        launchNames: rule.launchNames || [],
        attributes: rule.attributes || [],
        ruleDetails: tidyDetails(rule.ruleDetails),
      }))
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
