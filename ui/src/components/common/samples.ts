interface Sample {
  title: string;
  template: string;
}

/* eslint-disable no-template-curly-in-string */
const HEADER = [
  '${STATUS_ICON} <b><a href="${LAUNCH_LINK}">${LAUNCH_NAME} #${LAUNCH_NUMBER}</a></b>',
  '${#attribute:branch}${attribute:branch}${/attribute:branch}${#attribute:platform} · ${attribute:platform}${/attribute:platform}${#attribute:provider} · ${attribute:provider}${/attribute:provider}',
];

const ENGLISH: Sample[] = [
  {
    title: 'Full',
    template: [
      ...HEADER,
      '',
      'Passed ${PASSED} of ${TOTAL} (${PASS_RATE}) in ${LAUNCH_DURATION}',
      '${#FAILED}<b>Failed: ${FAILED}</b>${/FAILED}',
      '${#PRODUCT_BUG}🟥 Product bugs: ${PRODUCT_BUG}${/PRODUCT_BUG}',
      '${#AUTOMATION_BUG}🟨 Automation bugs: ${AUTOMATION_BUG}${/AUTOMATION_BUG}',
      '${#SYSTEM_ISSUE}🟦 System issues: ${SYSTEM_ISSUE}${/SYSTEM_ISSUE}',
      '${#TO_INVESTIGATE}⬛ To investigate: ${TO_INVESTIGATE}${/TO_INVESTIGATE}',
      '${#PREVIOUS_LAUNCH_NUMBER}',
      '',
      'Since <a href="${PREVIOUS_LAUNCH_LINK}">#${PREVIOUS_LAUNCH_NUMBER}</a>: new failures ${NEW_FAILED}, fixed ${FIXED}',
      '${/PREVIOUS_LAUNCH_NUMBER}',
      '${#NEW_FAILED}',
      '${NEW_FAILED_LIST}',
      '${/NEW_FAILED}',
    ].join('\n'),
  },
  {
    title: 'Short',
    template: [
      ...HEADER,
      'Failed ${FAILED} of ${TOTAL}${#NEW_FAILED}, <b>new ${NEW_FAILED}</b>${/NEW_FAILED}${#FIXED}, fixed ${FIXED}${/FIXED}',
    ].join('\n'),
  },
];

const RUSSIAN: Sample[] = [
  {
    title: 'Полное',
    template: [
      ...HEADER,
      '',
      'Прошло ${PASSED} из ${TOTAL} (${PASS_RATE}) за ${LAUNCH_DURATION}',
      '${#FAILED}<b>Упало: ${FAILED}</b>${/FAILED}',
      '${#PRODUCT_BUG}🟥 Баги продукта: ${PRODUCT_BUG}${/PRODUCT_BUG}',
      '${#AUTOMATION_BUG}🟨 Ошибки тестов: ${AUTOMATION_BUG}${/AUTOMATION_BUG}',
      '${#SYSTEM_ISSUE}🟦 Окружение: ${SYSTEM_ISSUE}${/SYSTEM_ISSUE}',
      '${#TO_INVESTIGATE}⬛ Разобрать: ${TO_INVESTIGATE}${/TO_INVESTIGATE}',
      '${#PREVIOUS_LAUNCH_NUMBER}',
      '',
      'По сравнению с <a href="${PREVIOUS_LAUNCH_LINK}">#${PREVIOUS_LAUNCH_NUMBER}</a>: новых падений ${NEW_FAILED}, починилось ${FIXED}',
      '${/PREVIOUS_LAUNCH_NUMBER}',
      '${#NEW_FAILED}',
      '${NEW_FAILED_LIST}',
      '${/NEW_FAILED}',
    ].join('\n'),
  },
  {
    title: 'Короткое',
    template: [
      ...HEADER,
      'Упало ${FAILED} из ${TOTAL}${#NEW_FAILED}, <b>новых ${NEW_FAILED}</b>${/NEW_FAILED}${#FIXED}, починилось ${FIXED}${/FIXED}',
    ].join('\n'),
  },
];
/* eslint-enable no-template-curly-in-string */

/** Ready templates, in Russian for a browser that knows it. */
export const getSamples = () =>
  navigator.languages.some((language) => language.startsWith('ru')) ? RUSSIAN : ENGLISH;
