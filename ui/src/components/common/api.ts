import { ExtensionProps, Rule, RuleDetails, SendResult } from './types';
import { getLaunchLink } from './utils';

type Utils = ExtensionProps['utils'];

/** A rule may be saved by something else than the form: with nulls, or with a number for the chat. */
const tidyDetails = (details: RuleDetails | null): RuleDetails => ({
  ...Object.fromEntries(Object.entries(details || {}).filter(([, value]) => value !== null)),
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
