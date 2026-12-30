import type { Rule } from './types';

/** The choices of ReportPortal for when to send, with its own labels. */
export const SEND_CASES: { [sendCase: string]: string } = {
  always: 'Always',
  more10: '> 10% of items have issues',
  more20: '> 20% of items have issues',
  more50: '> 50% of items have issues',
  failed: 'Launch has issues',
  toInvestigate: 'Launch has "To Investigate" items',
};

/**
 * A ready condition of this plugin, offered next to the choices of ReportPortal. A rule stores it as
 * an own condition.
 */
export const FAILED_TESTS = {
  label: 'There are failed tests',
  condition: '{statistics$executions$failed} > 0',
};

const TO_INVESTIGATE = '{statistics$defects$to_investigate$total}';
const DEFECTIVE_TESTS = ['product_bug', 'automation_bug', 'system_issue']
  .map((group) => `{statistics$defects$${group}$total}`)
  .concat(TO_INVESTIGATE)
  .join(' + ');

/**
 * The same choices as conditions. When the user switches to an own condition, it starts with the
 * previous choice. Only "Launch has issues" also counts the No Defect group.
 */
export const CONDITIONS: { [sendCase: string]: string } = {
  always: '',
  failed: `${DEFECTIVE_TESTS} + {statistics$defects$no_defect$total} > 0`,
  toInvestigate: `${TO_INVESTIGATE} > 0`,
  more10: `${DEFECTIVE_TESTS} > 10%`,
  more20: `${DEFECTIVE_TESTS} > 20%`,
  more50: `${DEFECTIVE_TESTS} > 50%`,
};

/**
 * Finds the text of a choice. The choice may be unknown, and a plain object also has names like
 * "constructor", so only the names written above count.
 */
const find = (texts: { [sendCase: string]: string }, sendCase: string) =>
  Object.keys(texts).includes(sendCase) ? texts[sendCase] : undefined;

export const findLabel = (sendCase: string) => find(SEND_CASES, sendCase);
export const findCondition = (sendCase: string) => find(CONDITIONS, sendCase);

/** Whether the choice of when to send waits for failures, which a passed launch usually has not. */
export const leavesPassedOut = ({
  sendCase,
  ruleDetails,
}: Pick<Rule, 'sendCase' | 'ruleDetails'>) =>
  ruleDetails.condition === undefined
    ? Boolean(findCondition(sendCase))
    : ruleDetails.condition === FAILED_TESTS.condition;

/**
 * The condition to check for a rule: its own one or the one that says the same as its choice. It is
 * undefined if there is nothing to check.
 */
export const getCheckedCondition = ({
  sendCase,
  ruleDetails,
}: Pick<Rule, 'sendCase' | 'ruleDetails'>) =>
  ruleDetails.condition ?? (findCondition(sendCase) || undefined);
