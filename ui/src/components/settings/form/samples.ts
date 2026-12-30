import { Sample } from '../controls/sampleButtons';

/** The start of the short messages. A launch without attributes has no second line. */
const HEADER = ['{status.icon} <b><a href="{link}">{name} #{number}</a></b>', '{attributes?}'];

const SHORT_ENGLISH = [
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
];

const SHORT_RUSSIAN = [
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
];

const PASSED_ENGLISH = [
  '',
  'Passed {statistics$executions$passed} of {statistics$executions$total} in {duration}',
  'Skipped: {statistics$executions$skipped?}',
  'Fixed since <a href="{previous.link}">#{previous.number}</a>: {fixed?}',
];

const PASSED_RUSSIAN = [
  '',
  'Прошло {statistics$executions$passed} из {statistics$executions$total} за {duration}',
  'Пропущено: {statistics$executions$skipped?}',
  'Починилось с <a href="{previous.link}">#{previous.number}</a>: {fixed?}',
];

/** The default message of the server in Russian. The lines and their order must be the same. */
const FULL_RUSSIAN = `<b>ЗАПУСК ЗАВЕРШЁН:</b>
<a href="{link}">{name}#{number}</a>

<b>Время начала:</b>
{startTime}

<b>Время окончания:</b>
{endTime}

<b>ID:</b>
{id}

<b>UUID:</b>
{uuid}

<b>Описание:</b>
{description}

<b>Атрибуты:</b>
[{attributes|=-}]

<b>Статистика выполнения:</b>
🔵 ВСЕГО: {statistics$executions$total}
🟢 ПРОШЛО: {statistics$executions$passed}
🔴 УПАЛО: {statistics$executions$failed}
⚪ ПРОПУЩЕНО: {statistics$executions$skipped}

<b>Статистика дефектов:</b>
🟥 БАГИ ПРОДУКТА: {statistics$defects$product_bug$total}
🟨 ОШИБКИ ТЕСТОВ: {statistics$defects$automation_bug$total}
🟦 ОКРУЖЕНИЕ: {statistics$defects$system_issue$total}
⬜ НЕ ДЕФЕКТ: {statistics$defects$no_defect$total}
⬛ РАЗОБРАТЬ: {statistics$defects$to_investigate$total}
`;

/** The default reply of the server in Russian. The lines and their order must be the same. */
const REPLY_RUSSIAN = `✅ <b>Разбор закончен:</b> <a href="{link}">{name} #{number}</a>

🟥 Баги продукта: {statistics$defects$product_bug$total?}
🟨 Ошибки тестов: {statistics$defects$automation_bug$total?}
🟦 Окружение: {statistics$defects$system_issue$total?}
⬜ Не дефект: {statistics$defects$no_defect$total?}
⬛ Осталось разобрать: {statistics$defects$to_investigate$total?}
`;

const makeShort = (lines: string[]) => [...HEADER, ...lines].join('\n');

/**
 * Ready messages in both languages, because only the user knows the language of the chat. "Full" is
 * the default message of the server. It is absent until the server has returned it. The texts do not
 * depend on the launch, so the form recognizes them in a saved rule.
 */
export const getSamples = (defaultTemplate: string): Sample[] => [
  { title: 'Full', template: defaultTemplate || undefined },
  { title: 'Short', template: makeShort(SHORT_ENGLISH) },
  { title: 'Полное', template: FULL_RUSSIAN },
  { title: 'Короткое', template: makeShort(SHORT_RUSSIAN) },
];

/** Ready messages about a passed launch. An empty text means the same message as for the others. */
export const PASSED_SAMPLES: Sample[] = [
  { title: 'Same as “Message”', template: '' },
  { title: 'Short', template: makeShort(PASSED_ENGLISH) },
  { title: 'Короткое', template: makeShort(PASSED_RUSSIAN) },
];

/**
 * Ready replies. The English one is the default of the server. It is absent until the server has
 * returned it.
 */
export const getReplySamples = (defaultReply: string): Sample[] => [
  { title: 'English', template: defaultReply || undefined },
  { title: 'Русский', template: REPLY_RUSSIAN },
];
