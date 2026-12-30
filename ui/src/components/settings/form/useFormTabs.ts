import { hasPassedMessage, hasTriage, isAutomatic } from '../../rules/ruleSettings';
import { Portal } from '../../types';
import { Tab } from '../controls/tabs';
import { RuleForm } from './useRuleForm';

/** The ids of the tabs and of their panels begin with it. */
export const TABS = 'telegram-form';

/** The tabs of the form. The first one is open at first. */
export type FormTab = 'main' | 'sending' | 'message' | 'passed' | 'triage' | 'more';

const describeSending = ({ rule, details }: Pick<RuleForm, 'rule' | 'details'>, isOn: boolean) => {
  if (!isAutomatic(details)) {
    return 'by hand';
  }
  return isOn && rule.enabled ? 'by itself' : 'off now';
};

/** The tabs with their states. The project switch of Telegram may be off. */
export const getTabs = (
  form: Pick<RuleForm, 'rule' | 'details' | 'mistakes' | 'isConditionWrong'>,
  isTelegramOn: boolean
): Tab<FormTab>[] => {
  const { details, mistakes } = form;
  return [
    {
      id: 'main',
      title: 'Bot and chat',
      state: '',
      isWrong: Boolean(mistakes.ruleName || mistakes.chatId || mistakes.apiKey),
    },
    {
      id: 'sending',
      title: 'Sending',
      state: describeSending(form, isTelegramOn),
      isWrong: form.isConditionWrong || Boolean(mistakes.attributes),
    },
    {
      id: 'message',
      title: 'Message',
      state: '',
    },
    {
      id: 'passed',
      title: 'Passed launch',
      state: hasPassedMessage(details) ? 'own text' : '',
    },
    { id: 'triage', title: 'Triage and reply', state: hasTriage(details) ? 'on' : '' },
    { id: 'more', title: 'More', state: '' },
  ];
};

/**
 * Shows the whole field. For a field of many lines the browser itself shows only the cursor, and the
 * rest stays under the buttons.
 */
const showField = (field: Element | null | undefined) =>
  field?.scrollIntoView?.({ block: 'nearest' });

const focusOn = (id: string) => {
  const field = document.getElementById(id);
  field?.focus();
  showField(field);
};

/**
 * Shows the field that the Tab key leads to and what Enter has added, and returns a function that moves the focus to a field,
 * on whatever tab it is. A field on a closed tab cannot get the focus before the tab is open.
 */
export const useFieldFocus = ({ React }: Portal['lib'], openTab: (tab: FormTab) => void) => {
  const { useEffect, useRef } = React;
  const wanted = useRef('');

  useEffect(() => {
    const id = wanted.current;
    wanted.current = '';
    if (id) {
      focusOn(id);
    }
  });

  useEffect(() => {
    const onKeyUp = ({ key, target }: KeyboardEvent) => {
      const field = target as Element;
      if (key === 'Tab' && field.closest?.('[role=tabpanel]')) {
        showField(field);
      } else if (key === 'Enter') {
        /** What Enter has added stands under the field. */
        showField(field.closest?.('[role=tabpanel] > div'));
      }
    };
    document.addEventListener('keyup', onKeyUp);
    return () => document.removeEventListener('keyup', onKeyUp);
  }, []);

  return (id: string) => {
    const panel = document.getElementById(id)?.closest('[role=tabpanel]');
    if (panel?.hasAttribute('hidden')) {
      wanted.current = id;
      openTab(panel.id.slice(TABS.length + 1) as FormTab);
    } else {
      focusOn(id);
    }
  };
};
