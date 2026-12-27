import { Attribute, Launch, Rule } from '../common/types';

export const SEND_CASES: { [sendCase: string]: string } = {
  always: 'Always',
  failed: 'Any test has a defect',
  toInvestigate: 'Any test is left to investigate',
  more10: 'More than 10% of tests have defects',
  more20: 'More than 20% of tests have defects',
  more50: 'More than 50% of tests have defects',
};

/** A new rule takes the bot of an existing one: a project mostly has one bot for all its chats. */
export const createRule = (rules: Rule[]): Rule => ({
  ruleName: '',
  type: 'telegram',
  enabled: true,
  sendCase: 'always',
  launchNames: [],
  attributes: [],
  attributesOperator: 'AND',
  ruleDetails: { chatId: '', apiKey: rules[0]?.ruleDetails.apiKey || '', messageTemplate: '' },
});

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

export const describeRule = ({ sendCase, launchNames, attributes, attributesOperator }: Rule) =>
  [
    launchNames.length ? launchNames.join(', ') : 'All launches',
    attributes.map(formatAttribute).join(attributesOperator === 'OR' ? ' or ' : ', '),
    SEND_CASES[sendCase] || sendCase,
  ]
    .filter(Boolean)
    .join(' · ');

/** Names what a rule cannot be saved with. */
export const findMistakes = ({ ruleName, attributes, ruleDetails }: Rule) => {
  const mistakes: { [field: string]: string } = {};
  if (!ruleName.trim()) {
    mistakes.ruleName = 'Name the rule';
  }
  if (!/^-?\d+$/.test((ruleDetails.chatId || '').trim())) {
    mistakes.chatId = 'The chat id is a number, such as -1001234567890';
  }
  if (!(ruleDetails.apiKey || '').trim()) {
    mistakes.apiKey = 'The bot token is needed to send';
  }
  if (attributes.some(({ value }) => !value)) {
    mistakes.attributes = 'An attribute needs a value: key:value';
  }
  return mistakes;
};
