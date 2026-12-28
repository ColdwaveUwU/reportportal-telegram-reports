import { Attribute, Launch, Rule } from '../common/types';

/** What ReportPortal itself can choose by. */
export const SEND_CASES: { [sendCase: string]: string } = {
  always: 'Always',
  failed: 'Any test has a defect',
  toInvestigate: 'Any test is left to investigate',
  more10: 'More than 10% of tests have defects',
  more20: 'More than 20% of tests have defects',
  more50: 'More than 50% of tests have defects',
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

/** What the server takes for a rule without these settings. */
export const DEFAULTS = {
  comparedBy: ['platform', 'provider', 'version?'],
  analysisQuietMinutes: 3,
  analysisLimitMinutes: 30,
};

/** A new rule takes from an existing one what mostly is the same in a project: the bot and the ways of its launches. */
export const createRule = (rules: Rule[]): Rule => {
  const {
    apiKey = '',
    comparedBy,
    analysisQuietMinutes,
    analysisLimitMinutes,
  } = rules[0]?.ruleDetails || {};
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
      comparedBy,
      analysisQuietMinutes,
      analysisLimitMinutes,
    },
  };
};

export const copyRule = ({ id, ...rule }: Rule): Rule => ({
  ...rule,
  ruleName: `${rule.ruleName} copy`,
});

export const formatAttribute = ({ key, value }: Attribute) => (key ? `${key}:${value}` : value);

export const parseAttribute = (text: string): Attribute => {
  const separator = text.indexOf(':');
  return separator > 0
    ? { key: text.slice(0, separator).trim(), value: text.slice(separator + 1).trim() }
    : { value: text };
};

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
  const { key, value } = parseAttribute(text);
  return key ? [key, parseValue(value)] : [value, true];
};

export const isLaunchOfRule = (
  { attributes, attributesOperator }: Rule,
  { attributes: own = [] }: Launch
) => {
  const has = ({ key, value }: Attribute) =>
    own.some((item) => item.value === value && (!key || item.key === key));
  return !attributes.length || attributesOperator === 'OR'
    ? !attributes.length || attributes.some(has)
    : attributes.every(has);
};

export const describeRule = ({
  sendCase,
  launchNames,
  attributes,
  attributesOperator,
  ruleDetails,
}: Rule) =>
  [
    launchNames.length ? launchNames.join(', ') : 'All launches',
    attributes.map(formatAttribute).join(attributesOperator === 'OR' ? ' or ' : ', '),
    ruleDetails.condition || SEND_CASES[sendCase] || sendCase,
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
  }
  if (!/^(-?\d+|@\w+)$/.test((ruleDetails.chatId || '').trim())) {
    mistakes.chatId = 'The chat is a number, such as -1001234567890, or @channel';
  }
  if (!(ruleDetails.apiKey || '').trim()) {
    mistakes.apiKey = 'The bot token is needed to send';
  }
  if (attributes.some(({ value }) => !value)) {
    mistakes.attributes = 'An attribute needs a value: key:value';
  }
  if (ruleDetails.condition && conditionProblem) {
    mistakes.condition = conditionProblem;
  }
  return mistakes;
};
