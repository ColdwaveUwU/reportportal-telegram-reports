import { LaunchValues } from './types';

interface Sample {
  title: string;
  template: string;
}

const TITLE = '{status.icon} <b><a href="{link}">{name} #{number}</a></b>';

const ENGLISH = {
  Full: [
    '',
    'Passed {statistics$executions$passed} of {statistics$executions$total} ({passingRate}) in {duration}',
    '<b>Failed: {statistics$executions$failed?}</b>',
    '🟥 Product bugs: {statistics$defects$product_bug$total?}',
    '🟨 Automation bugs: {statistics$defects$automation_bug$total?}',
    '🟦 System issues: {statistics$defects$system_issue$total?}',
    '⬛ To investigate: {statistics$defects$to_investigate$total?}',
    '',
    'Since <a href="{previous.link}">#{previous.number?}</a>: new failures {newFailures}, fixed {fixed}',
    '{newFailures.list?}',
  ],
  Short: [
    'Failed {statistics$executions$failed} of {statistics$executions$total}[, <b>new {newFailures?}</b>][, fixed {fixed?}]',
  ],
};

const RUSSIAN = {
  Полное: [
    '',
    'Прошло {statistics$executions$passed} из {statistics$executions$total} ({passingRate}) за {duration}',
    '<b>Упало: {statistics$executions$failed?}</b>',
    '🟥 Баги продукта: {statistics$defects$product_bug$total?}',
    '🟨 Ошибки тестов: {statistics$defects$automation_bug$total?}',
    '🟦 Окружение: {statistics$defects$system_issue$total?}',
    '⬛ Разобрать: {statistics$defects$to_investigate$total?}',
    '',
    'По сравнению с <a href="{previous.link}">#{previous.number?}</a>: новых падений {newFailures}, починилось {fixed}',
    '{newFailures.list?}',
  ],
  Короткое: [
    'Упало {statistics$executions$failed} из {statistics$executions$total}[, <b>новых {newFailures?}</b>][, починилось {fixed?}]',
  ],
};

/** The attributes of the launch the message is previewed for; one that another launch lacks is left out. */
const getAttributes = (values: LaunchValues) =>
  Object.keys(values)
    .filter((key) => key.startsWith('attributes.'))
    .map((key, index) => `[${index ? ' · ' : ''}{${key}?}]`)
    .join('');

/** Ready templates, in Russian for a browser that knows it. */
export const getSamples = (values: LaunchValues): Sample[] => {
  const isRussian = navigator.languages.some((language) => language.startsWith('ru'));
  const header = [TITLE, getAttributes(values)].filter(Boolean);
  return Object.entries(isRussian ? RUSSIAN : ENGLISH).map(([title, lines]) => ({
    title,
    template: [...header, ...lines].join('\n'),
  }));
};
