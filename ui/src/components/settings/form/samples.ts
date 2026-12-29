import { LaunchValues } from '../../types';
import { Sample } from '../controls/sampleButtons';
import { getAttributeKey, listAttributes } from '../controls/templateKeys';

const TITLE = '{status.icon} <b><a href="{link}">{name} #{number}</a></b>';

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

const ATTRIBUTES_SHOWN = 3;

/**
 * The attributes for the header of the short message. Uses the attributes the rule compares
 * launches by. If there are none, uses the first attributes of the launch. If another launch does
 * not have an attribute, its message skips it.
 */
const getAttributes = (values: LaunchValues, comparedBy: string[]) => {
  const own = listAttributes(values);
  const compared = comparedBy
    .map((key) => key.replace(/\?$/, ''))
    .filter((key) => own.includes(key));
  return (compared.length ? compared : own.slice(0, ATTRIBUTES_SHOWN))
    .map((key, index) => `[${index ? ' · ' : ''}{${getAttributeKey(key)}?}]`)
    .join('');
};

/**
 * Ready messages in both languages, because only the user knows the language of the chat. "Full" is
 * the default message of the server. It is empty until the server has returned it.
 */
export const getSamples = (
  values: LaunchValues,
  comparedBy: string[],
  defaultTemplate: string
): Sample[] => {
  const header = [TITLE, getAttributes(values, comparedBy)].filter(Boolean);
  const makeShort = (lines: string[]) => [...header, ...lines].join('\n');
  return [
    { title: 'Full', template: defaultTemplate },
    { title: 'Short', template: makeShort(SHORT_ENGLISH) },
    { title: 'Полное', template: FULL_RUSSIAN },
    { title: 'Короткое', template: makeShort(SHORT_RUSSIAN) },
  ];
};

/**
 * Ready replies. The English one is the default of the server. It is empty until the server has
 * returned it.
 */
export const getReplySamples = (defaultReply: string): Sample[] => [
  { title: 'English', template: defaultReply },
  { title: 'Русский', template: REPLY_RUSSIAN },
];
