import { Attribute, ExtensionProps, Launch, Rule, RuleDetails } from '../common/types';
import { isHidden } from '../common/utils';

/** The longest name ReportPortal keeps. */
export const NAME_LIMIT = 55;
const COPY = ' copy';

/** What ReportPortal itself can choose by, in its own words. */
export const SEND_CASES: { [sendCase: string]: string } = {
  always: 'Always',
  more10: '> 10% of items have issues',
  more20: '> 20% of items have issues',
  more50: '> 50% of items have issues',
  failed: 'Launch has issues',
  toInvestigate: 'Launch has "To Investigate" items',
};

/** Names a choice as the Notifications page of ReportPortal does, in the language it is shown in; one not known here stays as is. */
export const useSendCases = (lib: ExtensionProps['lib']) => {
  const { formatMessage } = lib.useIntl();
  return (sendCase: string) =>
    SEND_CASES[sendCase]
      ? formatMessage({
          id: `AddEditNotificationCaseModal.dropdownValue${sendCase[0].toUpperCase()}${sendCase.slice(
            1
          )}`,
          defaultMessage: SEND_CASES[sendCase],
        })
      : sendCase;
};

const TO_INVESTIGATE = '{statistics$defects$to_investigate$total}';
const DEFECTIVE_TESTS = ['product_bug', 'automation_bug', 'system_issue']
  .map((group) => `{statistics$defects$${group}$total}`)
  .concat(TO_INVESTIGATE)
  .join(' + ');

/** The same choices written as conditions: one's own begins with the one it replaces. Only the first counts No Defect. */
export const CONDITIONS: { [sendCase: string]: string } = {
  always: '',
  failed: `${DEFECTIVE_TESTS} + {statistics$defects$no_defect$total} > 0`,
  toInvestigate: `${TO_INVESTIGATE} > 0`,
  more10: `${DEFECTIVE_TESTS} > 10%`,
  more20: `${DEFECTIVE_TESTS} > 20%`,
  more50: `${DEFECTIVE_TESTS} > 50%`,
};

/** The rule of an id among those the server has now. */
export const findRule = (rules: Rule[], id: number | undefined) => {
  const found = rules.find((rule) => rule.id === id);
  if (!found) {
    throw new Error('The rule is no longer in the project');
  }
  return found;
};

/** A rule without the order of its names and attributes, which the server does not keep. */
const toText = ({
  launchNames,
  attributes,
  ...rule
}: Partial<Rule> & Pick<Rule, 'launchNames' | 'attributes'>) =>
  JSON.stringify([
    rule,
    [...launchNames].sort(),
    attributes.map(({ key, value }) => JSON.stringify([key || '', value])).sort(),
  ]);

/** Whether a rule is as it was when the server gave it before. */
export const isSameRule = (rule: Rule, before: Rule) => toText(rule) === toText(before);

/** Whether the message of a rule is followed by a triage: only when the user has switched that on. */
export const hasTriage = ({ triage }: RuleDetails) => triage === true;

/** The settings that change something: the texts of a triage stay in a rule while it is off, to come back with it. */
export const dropUnused = ({ triageText, triageReply, ...details }: RuleDetails): RuleDetails =>
  hasTriage(details) ? { ...details, triageText, triageReply } : details;

/**
 * What a rule sends, where, about which launches and when. Not how it is named, whether it is on and which bot it has: the
 * token is encrypted, each time in another way.
 */
const describeSending = ({
  launchNames,
  attributes,
  attributesOperator,
  sendCase,
  ruleDetails,
}: Rule) => {
  const { automatic, apiKey, comparedBy, ...details } = dropUnused(ruleDetails);
  const known = Object.entries(details).filter(([, value]) => value !== undefined && value !== '');
  const launches = toText({ launchNames, attributes });
  return JSON.stringify([launches, attributesOperator, sendCase, known.sort()]);
};

/** One that says nothing of the comparison has the default of the server, which the form writes in its copy. */
const isComparedAlike = ({ ruleDetails: one }: Rule, { ruleDetails: other }: Rule) =>
  !one.comparedBy ||
  !other.comparedBy ||
  JSON.stringify(one.comparedBy) === JSON.stringify(other.comparedBy);

/** Another rule that does the same. ReportPortal looks for one too, but cannot see through the encrypted chats. */
export const findTwin = (rules: Rule[], rule: Rule) =>
  rules.find(
    (other) =>
      other.id !== rule.id &&
      describeSending(other) === describeSending(rule) &&
      isComparedAlike(other, rule)
  );

/** Whether a rule reports finished launches by itself: only when the user has switched that on. */
export const isAutomatic = ({ automatic }: RuleDetails) => automatic === true;

export const switchAutomatic = (rule: Rule, isOn: boolean): Rule => ({
  ...rule,
  ruleDetails: { ...rule.ruleDetails, automatic: isOn || undefined },
});

/** The text to copy of a rule that gets the triage; the links open the launch in ReportPortal. */
export const TRIAGE_TEXT = 'Analyze the launch {link}';

/** The rule a new one takes the bot from: mostly there is one bot in a project. */
export const findTokenSource = (rules: Rule[]) =>
  rules.find(({ ruleDetails }) => ruleDetails.apiKey?.trim());

/** A new rule takes the bot and the waiting times from an existing one, and compares launches by the name alone. */
export const createRule = (source?: Rule): Rule => {
  const { apiKey = '', analysisQuietMinutes, analysisLimitMinutes } = source?.ruleDetails || {};
  return {
    ruleName: '',
    type: 'telegram',
    enabled: true,
    sendCase: 'always',
    launchNames: [],
    attributes: [],
    attributesOperator: 'AND',
    ruleDetails: {
      chatId: '',
      apiKey,
      messageTemplate: '',
      comparedBy: [],
      analysisQuietMinutes,
      analysisLimitMinutes,
    },
  };
};

/** A copy does not report by itself, as any new rule: a launch would bring the same message twice. */
export const copyRule = ({ id, ...rule }: Rule): Rule => ({
  ...switchAutomatic(rule, false),
  ruleName:
    Array.from(rule.ruleName)
      .slice(0, NAME_LIMIT - COPY.length)
      .join('') + COPY,
});

export const formatAttribute = ({ key, value }: Attribute) => (key ? `${key}:${value}` : value);

/** Reads a text as JSON where it is JSON. A number too long for JavaScript would lose digits, so it stays a text. */
const parseValue = (text: string): unknown => {
  try {
    const value = JSON.parse(text);
    return typeof value === 'number' && String(value) !== text ? text : value;
  } catch {
    return text;
  }
};

/** Writes name:value so that parseOption reads the same: a text that looks like something else goes in quotes. */
export const formatOption = ([name, value]: [string, unknown]) => {
  const isPlain =
    typeof value === 'string' && value === value.trim() && parseValue(value) === value;
  return `${name}:${isPlain ? value : JSON.stringify(value)}`;
};

/** Reads name:value, where the value may be of any type of JSON; a name alone switches the option on. */
export const parseOption = (text: string): [string, unknown] => {
  const separator = text.indexOf(':');
  return separator > 0
    ? [text.slice(0, separator).trim(), parseValue(text.slice(separator + 1).trim())]
    : [text, true];
};

/** Whether the rule reports the launch, by the name and the attributes; the server compares them in the same way. */
export const isLaunchOfRule = (
  { launchNames, attributes, attributesOperator }: Rule,
  { name, attributes: own = [] }: Launch
) => {
  const has = ({ key, value }: Attribute) =>
    own.some((item) => item.value === value && (!key || item.key === key));
  const isNamed = !launchNames.length || launchNames.includes(name);
  const isMarked =
    !attributes.length ||
    (attributesOperator === 'OR' ? attributes.some(has) : attributes.every(has));
  return isNamed && isMarked;
};

/**
 * The attributes of a rule as a filter of the launches of ReportPortal. A comma parts the attributes there, so one with
 * a comma cannot be searched by, and the filter finds more than the rule reports.
 */
export const getAttributesFilter = ({ attributes, attributesOperator }: Rule) => {
  const isAny = attributesOperator === 'OR';
  const searched = attributes.map(formatAttribute).filter((text) => text && !text.includes(','));
  return searched.length && (!isAny || searched.length === attributes.length)
    ? `&filter.${isAny ? 'any' : 'has'}.compositeAttribute=${encodeURIComponent(
        searched.join(',')
      )}`
    : '';
};

export const describeRule = (
  { sendCase, launchNames, attributes, attributesOperator, ruleDetails }: Rule,
  describeCase: (sendCase: string) => string
) =>
  [
    launchNames.length ? launchNames.join(', ') : 'All launches',
    attributes.map(formatAttribute).join(attributesOperator === 'OR' ? ' or ' : ', '),
    isAutomatic(ruleDetails) ? ruleDetails.condition || describeCase(sendCase) : 'Only by hand',
    hasTriage(ruleDetails) && 'Triage',
  ]
    .filter(Boolean)
    .join(' · ');

/** Names what a rule cannot be saved with. */
export const findMistakes = (
  { ruleName, attributes, ruleDetails }: Rule,
  conditionProblem: string
) => {
  const mistakes: { [field: string]: string } = {};
  if (!ruleName.trim()) {
    mistakes.ruleName = 'Name the rule';
  } else if (Array.from(ruleName.trim()).length > NAME_LIMIT) {
    mistakes.ruleName = `The name is longer than ${NAME_LIMIT} characters`;
  }
  const chat = (ruleDetails.chatId || '').trim();
  if (!isHidden(chat) && !/^(-?\d+|@\w+)$/.test(chat)) {
    mistakes.chatId = `${
      chat ? 'The chat is' : 'Enter the chat:'
    } a number, such as -1001234567890, or @channel`;
  }
  if (!(ruleDetails.apiKey || '').trim()) {
    mistakes.apiKey = 'The bot token is needed to send';
  }
  if (attributes.some(({ value }) => !value)) {
    mistakes.attributes = 'An attribute needs a value';
  }
  if (isAutomatic(ruleDetails) && ruleDetails.condition && conditionProblem) {
    mistakes.condition = conditionProblem;
  }
  return mistakes;
};
