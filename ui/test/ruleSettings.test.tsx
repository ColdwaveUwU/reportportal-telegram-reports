import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';

import { getButton, getField, openRule, openSettings, saveRule } from './renderSettings';
import { createReportPortal, makeRule, SERVER_DEFAULTS } from './reportPortal';

const RULES = 'settings/notification';

describe('the settings the server has defaults for', () => {
  it('show its defaults in the empty fields and its limit of the length', async () => {
    const portal = createReportPortal({ rules: [makeRule({ details: { language: 'ru' } })] });
    await openRule(portal);
    expect(screen.getByText('20 of 5000 characters')).toBeTruthy();
    expect(getField('Send when auto-analysis is quiet for, minutes').placeholder).toBe('4');
    expect(getField('Wait for it at most, minutes').placeholder).toBe('40');
    expect(screen.getByLabelText<HTMLInputElement>(/^Time zone/).placeholder).toBe('UTC');
    expect(screen.getByLabelText<HTMLInputElement>(/^One line/).placeholder).toBe(
      SERVER_DEFAULTS.failureLine
    );
    const language = screen.getByLabelText<HTMLInputElement>(/^Language/);
    expect(language.value).toBe('ru');
    expect(language.placeholder).toBe('');
  });

  it('are previewed and saved, without the token, the chat and the options in the preview', async () => {
    const portal = createReportPortal({
      rules: [makeRule({ details: { telegramOptions: { protect_content: true } } })],
    });
    await openRule(portal);
    fireEvent.change(screen.getByLabelText(/^Time zone/), { target: { value: '+03:00' } });
    fireEvent.change(screen.getByLabelText(/^Language/), { target: { value: 'ru' } });
    fireEvent.change(screen.getByLabelText(/^One line/), { target: { value: '- {name}' } });
    const added = { timeZone: '+03:00', language: 'ru', failureLine: '- {name}' };
    await waitFor(() => expect(portal.getSent('put', 'previewMessage').pop()).toMatchObject(added));
    portal.getSent('put', 'previewMessage').forEach((asked) => {
      expect(asked).not.toHaveProperty('apiKey');
      expect(asked).not.toHaveProperty('chatId');
      expect(asked).not.toHaveProperty('telegramOptions');
    });
    expect((await saveRule(portal)).ruleDetails).toMatchObject(added);
  });

  it('keep the comparison an old rule works by, and an empty one stays empty', async () => {
    const old = makeRule({ details: { comparedBy: undefined } });
    const portal = createReportPortal({ rules: [old] });
    await openRule(portal);
    expect(getButton('platform ×')).toBeTruthy();
    await userEvent.type(getField('Name'), ' 2');
    expect((await saveRule(portal)).ruleDetails.comparedBy).toEqual(SERVER_DEFAULTS.comparedBy);

    await userEvent.click(getButton('Add a rule'));
    await userEvent.type(getField('Name'), 'New');
    await userEvent.type(getField('Chat'), '-5');
    await userEvent.click(getButton('Create'));
    await waitFor(() =>
      expect(portal.getSent('post', RULES)[0]?.ruleDetails.comparedBy).toEqual([])
    );
  });
});

describe('a rule with settings of a wrong type', () => {
  it('is opened with what the server works by (7)', async () => {
    const rule = makeRule();
    const portal = createReportPortal({
      rules: [{ ...rule, ruleDetails: { ...rule.ruleDetails, comparedBy: 'platform' } } as any],
    });
    await openRule(portal);
    expect(await screen.findByRole('button', { name: 'version? ×' })).toBeTruthy();
  });
});

describe('a new rule', () => {
  it('says which rule its token is from, until the token is changed', async () => {
    await openSettings(createReportPortal());
    await userEvent.click(getButton('Add a rule'));
    expect(screen.getByText('Taken from the rule “Nightly”')).toBeTruthy();
    await userEvent.type(getField('Bot token'), '1');
    expect(screen.queryByText(/^Taken from/)).toBeNull();
  });
});

describe('when to send', () => {
  it('is named as in ReportPortal, and a choice not known here is kept', async () => {
    const portal = createReportPortal({ rules: [makeRule({ sendCase: 'more75' })] });
    await openRule(portal);
    const choice = getField('When to send');
    expect(choice.value).toBe('more75');
    expect(
      within(choice)
        .getAllByRole('option')
        .map(({ textContent }) => textContent)
    ).toEqual([
      'Always',
      '> 10% of items have issues',
      '> 20% of items have issues',
      '> 50% of items have issues',
      'Launch has issues',
      'Launch has "To Investigate" items',
      'more75',
      'By a condition of my own',
    ]);
    await userEvent.type(getField('Name'), ' 2');
    expect((await saveRule(portal)).sendCase).toBe('more75');
  });
});
