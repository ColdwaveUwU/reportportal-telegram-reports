/** The choices of ReportPortal for when to send, with its own labels. */
export const SEND_CASES: { [sendCase: string]: string } = {
  always: 'Always',
  more10: '> 10% of items have issues',
  more20: '> 20% of items have issues',
  more50: '> 50% of items have issues',
  failed: 'Launch has issues',
  toInvestigate: 'Launch has "To Investigate" items',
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
