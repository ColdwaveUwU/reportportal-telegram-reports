import { fireEvent, screen } from '@testing-library/react';
import { expect, it } from 'vitest';

import { RuleDetails } from '../src/components/rules/ruleSettings';
import { openRule, saveRule } from './renderSettings';
import { createReportPortal, encrypt, makeRule } from './reportPortal';

interface Field {
  label: string | RegExp;
  /** The text to type. If it is absent, the field is a checkbox and gets a click. */
  typed?: string;
  /** The value in the saved rule. A setting that is switched off is absent. */
  saved?: unknown;
}

/** The type requires every setting. So a new setting cannot be left without a field in the form. */
const FIELDS: { [Name in keyof Required<RuleDetails>]: Field } = {
  chatId: { label: 'Chat', typed: '-1002', saved: encrypt('-1002') },
  apiKey: { label: 'Bot token', typed: '2:new', saved: encrypt('2:new') },
  messageTemplate: { label: 'Message template', typed: 'Bye', saved: 'Bye' },
  passedTemplate: { label: 'Template for passed launches', typed: 'Fine', saved: 'Fine' },
  automatic: { label: 'Auto-report' },
  condition: { label: 'Condition', typed: '2 > 0', saved: '2 > 0' },
  analysisQuietMinutes: { label: /^Send when auto-analysis is quiet/, typed: '2', saved: 2 },
  analysisLimitMinutes: { label: /^Wait for it at most/, typed: '7', saved: 7 },
  comparedBy: { label: /^Compare with the previous launch/, typed: 'os', saved: ['os'] },
  timeZone: { label: /^Time zone of dates/, typed: 'CET', saved: 'CET' },
  language: { label: /^Language of months/, typed: 'ru', saved: 'ru' },
  failureLine: { label: /^One line of/, typed: '{name}', saved: '{name}' },
  telegramOptions: { label: 'Options of Telegram', typed: 'a:1', saved: { a: 1 } },
  triage: { label: 'Triage' },
  triageText: { label: 'Text to copy', typed: '/check', saved: '/check' },
  triageReply: { label: 'Reply when the triage is done', typed: 'Done', saved: 'Done' },
};

it.each(Object.entries(FIELDS))('the setting "%s" is changed by its field', async (name, field) => {
  const details = { triage: true, triageText: 'Text', condition: '1 > 0' };
  const portal = createReportPortal({ rules: [makeRule({ details })] });
  await openRule(portal);
  const input = screen.getByLabelText(field.label);
  if (field.typed === undefined) {
    fireEvent.click(input);
  } else {
    fireEvent.change(input, { target: { value: field.typed } });
  }
  expect((await saveRule(portal)).ruleDetails[name]).toEqual(field.saved);
});
