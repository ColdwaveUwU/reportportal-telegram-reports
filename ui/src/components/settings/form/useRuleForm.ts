import { findMistakes, isNameTaken, Mistakes } from '../../rules/rule';
import { isAutomatic, isSentAlike, RuleDetails } from '../../rules/ruleSettings';
import { Rule } from '../../rules/types';
import { Portal } from '../../types';
import { describeError } from '../../utils';
import { addDrafts, Drafts, NO_DRAFTS } from './drafts';
import { ConditionState } from './usePreviewAnswers';

/** The field for each mistake, in the order of the form. */
export const FIELD_IDS: { [Field in keyof Required<Mistakes>]: string } = {
  ruleName: 'telegram-name',
  chatId: 'telegram-chat',
  apiKey: 'telegram-token',
  condition: 'telegram-condition',
  attributes: 'telegram-attribute-value',
};

/** A mistake is shown when the text has not changed for this many milliseconds. */
export const MISTAKE_DELAY = 1000;

const focusFirst = (mistakes: Mistakes) => {
  const wrong = Object.entries(FIELD_IDS).find(([field]) => field in mistakes);
  document.getElementById(wrong?.[1] || '')?.focus();
};

interface RuleFormOptions {
  saved: Rule;
  names: string[];
  /** The default of the server for comparedBy. It is undefined until the server has returned it. */
  comparedByDefault: string[] | undefined;
  getCondition: (condition: string | undefined) => ConditionState;
  onSave: (rule: Rule) => Promise<void>;
  onClose: () => void;
}

/** Holds the rule while the user edits it, finds its mistakes and saves it. */
export const useRuleForm = (
  { React }: Portal['lib'],
  { saved, names, comparedByDefault, getCondition, onSave, onClose }: RuleFormOptions
) => {
  const { useEffect, useRef, useState } = React;
  const [rule, setRule] = useState(saved);
  const [drafts, setDrafts] = useState(NO_DRAFTS);
  /** After the first attempt to save, all the mistakes are shown at once. */
  const [isTried, setTried] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const details = rule.ruleDetails;
  const condition = getCondition(details.condition);

  /** The rule to save: with the texts that the user has typed but not added. */
  const whole = addDrafts(rule, drafts, comparedByDefault);
  const isKeyAlone = Boolean(drafts.attribute.key.trim() && !drafts.attribute.value.trim());
  const isDirty = isKeyAlone || JSON.stringify(whole) !== JSON.stringify(saved);

  const findAllMistakes = (): Mistakes => ({
    ...findMistakes(whole, condition.problem),
    ...(rule.ruleName !== saved.ruleName &&
      isNameTaken(rule.ruleName, names) && { ruleName: 'Another rule has this name' }),
    ...(isKeyAlone && { attributes: 'Type a value for the key, or clear the key' }),
  });

  /**
   * Before the first attempt to save, a mistake is shown only in a field that has a text, and only
   * when the user has stopped typing in it. An empty field is not a mistake yet.
   */
  const typed = {
    ruleName: rule.ruleName,
    chatId: details.chatId || '',
    apiKey: details.apiKey || '',
  };
  const [settled, setSettled] = useState<{ [Field in keyof typeof typed]: string | null }>(typed);
  useEffect(() => {
    /** The pause starts again in a changed field, even if the user brings its old text back. */
    setSettled((before) => ({
      ruleName: before.ruleName === typed.ruleName ? typed.ruleName : null,
      chatId: before.chatId === typed.chatId ? typed.chatId : null,
      apiKey: before.apiKey === typed.apiKey ? typed.apiKey : null,
    }));
    const timer = setTimeout(() => setSettled(typed), MISTAKE_DELAY);
    return () => clearTimeout(timer);
    // eslint-disable-next-line react-hooks/exhaustive-deps -- "typed" is a new object every time
  }, [typed.ruleName, typed.chatId, typed.apiKey]);

  const findShownMistakes = (): Mistakes => {
    const { ruleName, chatId, apiKey } = findAllMistakes();
    const show = (field: keyof typeof typed, mistake: string | undefined) =>
      typed[field].trim() && typed[field] === settled[field] ? mistake : undefined;
    return {
      ruleName: show('ruleName', ruleName),
      chatId: show('chatId', chatId),
      apiKey: show('apiKey', apiKey),
    };
  };

  const change = (changes: Partial<Rule>) => setRule((current) => ({ ...current, ...changes }));
  const changeDetails = (changes: RuleDetails) =>
    setRule((current) => ({ ...current, ruleDetails: { ...current.ruleDetails, ...changes } }));
  const changeDrafts = (changes: Partial<Drafts>) =>
    setDrafts((current) => ({ ...current, ...changes }));

  /**
   * If a colleague has changed the rule, "saved" is replaced by their version. The user cannot see
   * two things in the form: whether the rule is on, and the encrypted bot token. The form takes
   * both from the new version. A token that the user has typed stays.
   */
  const opened = useRef(saved);
  useEffect(() => {
    const { id, ruleDetails } = opened.current;
    const before = ruleDetails.apiKey;
    opened.current = saved;
    /** The rule has just been created. The form goes on with it as with any saved rule. */
    if (saved.id !== id) {
      setRule(saved);
      setDrafts(NO_DRAFTS);
      setTried(false);
      setBusy(false);
      return;
    }
    setRule((current) => {
      const { apiKey: own } = current.ruleDetails;
      const apiKey = own === before ? saved.ruleDetails.apiKey : own;
      return {
        ...current,
        enabled: saved.enabled,
        ruleDetails: { ...current.ruleDetails, apiKey },
      };
    });
  }, [saved]);

  const save = () => {
    setTried(true);
    const mistakes = findAllMistakes();
    if (Object.keys(mistakes).length) {
      focusFirst(mistakes);
      return;
    }
    if (saved.id && !isDirty) {
      onClose();
      return;
    }
    setBusy(true);
    setError('');
    onSave({
      ...whole,
      sendCase: details.condition === undefined ? rule.sendCase : 'always',
      ruleName: rule.ruleName.trim(),
      ruleDetails: {
        ...whole.ruleDetails,
        chatId: details.chatId?.trim(),
        apiKey: (details.apiKey || '').trim(),
        comparedBy: whole.ruleDetails.comparedBy || comparedByDefault,
      },
    }).catch((reason) => {
      setError(describeError(reason));
      setBusy(false);
    });
  };

  /**
   * Returns the id of the saved rule if it would send what the form shows. Otherwise returns an
   * empty string. The text may differ from the saved one. It must not be empty, because the server
   * would send the saved text then.
   */
  const getSenderId = (text: 'messageTemplate' | 'triageReply') =>
    isSentAlike(details, saved.ruleDetails) && (details[text]?.trim() || !saved.ruleDetails[text])
      ? String(saved.id || '')
      : '';

  return {
    saved,
    rule,
    details,
    drafts,
    condition,
    whole,
    mistakes: isTried ? findAllMistakes() : findShownMistakes(),
    /** An old rule may not have this setting. The default of the server is shown then. */
    comparedBy: details.comparedBy || comparedByDefault,
    isDirty,
    /** A condition must be checked before the rule is saved. */
    canSave: !(isAutomatic(details) && condition.isPending),
    busy,
    error,
    change,
    changeDetails,
    changeDrafts,
    getSenderId,
    save,
    close: onClose,
  };
};

export type RuleForm = ReturnType<typeof useRuleForm>;
