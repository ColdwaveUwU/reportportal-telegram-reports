import { formatAttribute } from './launches';
import { PLUGIN } from './plugin';
import { areTwins, hasPassedMessage, hasTriage, isAutomatic, isEncrypted } from './ruleSettings';
import { FAILED_TESTS } from './sendCase';
import { Rule } from './types';

/** ReportPortal does not store longer rule names. */
export const NAME_LIMIT = 55;
const COPY = ' copy';

/** Finds a rule by id, or throws an error if somebody has deleted it. */
export const findRule = (rules: Rule[], id: number | undefined) => {
  const found = rules.find((rule) => rule.id === id);
  if (!found) {
    throw new Error('The rule is no longer in the project');
  }
  return found;
};

/**
 * Writes a rule as a text to compare it. Names and attributes are sorted, because the server does
 * not keep their order.
 */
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

/** Whether nobody has changed the rule since it was loaded. */
export const isSameRule = (rule: Rule, before: Rule) => toText(rule) === toText(before);

/**
 * Whether two rules have the same settings, however they are written: an empty value equals an
 * absent one, and the order does not matter.
 */
export const hasSameSettings = (rule: Rule, other: Rule) => {
  const [one, two] = [rule, other].map(({ ruleDetails, ...parts }) =>
    toText({
      ...parts,
      ruleDetails: Object.fromEntries(
        Object.entries(ruleDetails)
          .filter(
            ([, value]) => value !== undefined && !['""', '{}'].includes(JSON.stringify(value))
          )
          .sort(([first], [second]) => (first < second ? -1 : 1))
      ),
    })
  );
  return one === two;
};

/** The part of a rule that chooses the launches. */
const describeLaunches = ({ launchNames, attributes, attributesOperator, sendCase }: Rule) =>
  JSON.stringify([toText({ launchNames, attributes }), attributesOperator, sendCase]);

/**
 * Finds another rule that sends the same messages to the same chat. The name and the switch do not
 * matter. ReportPortal has such a check too, but it cannot compare encrypted chats.
 */
export const findTwin = (rules: Rule[], rule: Rule) =>
  rules.find(
    (other) =>
      other.id !== rule.id &&
      describeLaunches(other) === describeLaunches(rule) &&
      areTwins(other.ruleDetails, rule.ruleDetails)
  );

export const switchAutomatic = (rule: Rule, isOn: boolean): Rule => ({
  ...rule,
  ruleDetails: { ...rule.ruleDetails, automatic: isOn || undefined },
});

/** The text to copy that a rule gets when the user turns on the triage. */
export const TRIAGE_TEXT = 'Analyze the launch {link}';

/**
 * The first rule that has a bot token. A new rule takes its token, because a project usually has
 * one bot.
 */
export const findTokenSource = (rules: Rule[]) =>
  rules.find(({ ruleDetails }) => ruleDetails.apiKey?.trim());

/**
 * Creates an empty rule. The bot token and the waiting times come from an existing rule. The
 * previous launch is found by name only.
 */
export const createRule = (source?: Rule): Rule => {
  const { apiKey = '', analysisQuietMinutes, analysisLimitMinutes } = source?.ruleDetails || {};
  return {
    ruleName: '',
    type: PLUGIN,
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

/**
 * Whether another rule has this name. ReportPortal does not allow two Telegram rules with the same
 * name in a project, and it ignores case.
 */
export const isNameTaken = (name: string, names: string[]) =>
  names.some((other) => other.trim().toLowerCase() === name.trim().toLowerCase());

const nameCopy = (name: string, names: string[]) => {
  for (let number = 1; ; number += 1) {
    const ending = number > 1 ? `${COPY} ${number}` : COPY;
    const copy =
      Array.from(name)
        .slice(0, NAME_LIMIT - ending.length)
        .join('') + ending;
    if (!isNameTaken(copy, names)) {
      return copy;
    }
  }
};

/**
 * Copies a rule and gives it a free name. Auto-report is off in the copy, otherwise every launch
 * would send the same message twice.
 */
export const copyRule = ({ id, ...rule }: Rule, names: string[]): Rule => ({
  ...switchAutomatic(rule, false),
  ruleName: nameCopy(rule.ruleName, names),
});

/** An own condition takes the place of the choice of ReportPortal. An empty one is always met. */
const describeWhen = (
  { sendCase, ruleDetails: { condition } }: Rule,
  describeCase: (sendCase: string) => string
) => {
  if (condition === undefined) {
    return describeCase(sendCase);
  }
  return condition === FAILED_TESTS.condition
    ? FAILED_TESTS.label
    : condition.trim() || describeCase('always');
};

export const describeRule = (rule: Rule, describeCase: (sendCase: string) => string) => {
  const { enabled, launchNames, attributes, attributesOperator, ruleDetails } = rule;
  return [
    !enabled && 'Switched off',
    launchNames.length ? launchNames.join(', ') : 'All launches',
    attributes.map(formatAttribute).join(attributesOperator === 'OR' ? ' or ' : ', '),
    isAutomatic(ruleDetails) ? describeWhen(rule, describeCase) : 'Only by hand',
    hasPassedMessage(ruleDetails) && 'own text for passed',
    hasTriage(ruleDetails) && 'Triage',
  ]
    .filter(Boolean)
    .join(' · ');
};

/**
 * The mistakes of a rule, by field. For a new kind of mistake, add its name here and its field to
 * FIELD_IDS in the form.
 */
export type Mistakes = {
  [Field in 'ruleName' | 'chatId' | 'apiKey' | 'attributes' | 'condition']?: string;
};

/** Finds the mistakes that do not allow the rule to be saved. */
export const findMistakes = (
  { ruleName, attributes, ruleDetails }: Rule,
  conditionProblem: string
): Mistakes => {
  const mistakes: Mistakes = {};
  if (!ruleName.trim()) {
    mistakes.ruleName = 'Name the rule';
  } else if (Array.from(ruleName.trim()).length > NAME_LIMIT) {
    mistakes.ruleName = `The name is longer than ${NAME_LIMIT} characters`;
  }
  const chat = (ruleDetails.chatId || '').trim();
  if (!isEncrypted(chat) && !/^(-?\d+|@\w+)$/.test(chat)) {
    mistakes.chatId = `${
      chat ? 'This is not a chat: enter' : 'Enter the chat:'
    } a number, such as -1001234567890, or @channel`;
  }
  const token = (ruleDetails.apiKey || '').trim();
  if (!token) {
    mistakes.apiKey = 'The bot token is needed to send';
  } else if (!isEncrypted(token) && !/^\d+:[\w-]+$/.test(token)) {
    mistakes.apiKey =
      'This is not a whole token. It looks like 1234567890:AAE…: copy it from BotFather as it is';
  }
  if (attributes.some(({ value }) => !value)) {
    mistakes.attributes = 'An attribute needs a value';
  }
  if (isAutomatic(ruleDetails) && ruleDetails.condition && conditionProblem) {
    mistakes.condition = conditionProblem;
  }
  return mistakes;
};
