import type { MouseEvent } from 'react';

import common from '../common/common.scss';
import { KeyedText } from '../common/keyedText';
import { LivePreview } from '../common/livePreview';
import { MessagePreview } from '../common/messagePreview';
import { SampleButtons } from '../common/sampleButtons';
import { getSamples } from '../common/samples';
import {
  DefectTypes,
  ExtensionProps,
  LaunchValues,
  Preview,
  Rule,
  RuleDefaults,
  RuleDetails,
} from '../common/types';
import { describeError, isHidden } from '../common/utils';
import { AttributesInput, EMPTY_DRAFT } from './attributesInput';
import { ChipsInput } from './chipsInput';
import { MoreSettings } from './moreSettings';
import {
  CONDITIONS,
  dropUnused,
  findMistakes,
  hasTriage,
  isAutomatic,
  NAME_LIMIT,
  SEND_CASES,
  useSendCases,
} from './rules';
import styles from './settings.scss';
import { TriageSettings } from './triageSettings';

const OWN_CONDITION = 'condition';
const ATTRIBUTE = 'attributes.';

/** What the server said about a condition; nothing when it did not answer. The launch is empty when there is none. */
interface ConditionCheck {
  condition: string;
  launchId: string;
  preview: Preview | null;
}

/** What a message is sent with besides its template and the time to send it. */
const getDelivery = (details: RuleDetails) => {
  const { messageTemplate, automatic, condition, triageReply, ...delivery } = dropUnused(details);
  return JSON.stringify(delivery);
};

/**
 * A field that loses the focus may add a line to the form, and the button would move away between the press and the
 * release of the mouse, so the press leaves the focus where it is.
 */
const keepInPlace = (event: MouseEvent) => event.preventDefault();

interface RuleEditorProps {
  lib: ExtensionProps['lib'];
  utils: ExtensionProps['utils'];
  project: string;
  saved: Rule;
  /** The name of the rule the bot token of a new one comes from; empty when it comes from none. */
  tokenSource: string;
  launchNames: string[];
  defectTypes: DefectTypes;
  /** Whether the project sends anything by itself. */
  isTelegramOn: boolean;
  onSave: (rule: Rule) => Promise<void>;
  onClose: () => void;
}

/** Everything a rule has - the chat, when to send, the message - with the message of a launch beside it. */
export const RuleEditor = ({
  lib,
  utils,
  project,
  saved,
  tokenSource,
  launchNames,
  defectTypes,
  isTelegramOn,
  onSave,
  onClose,
}: RuleEditorProps) => {
  const { useEffect, useMemo, useRef, useState } = lib.React;
  const describeCase = useSendCases(lib);
  const [rule, setRule] = useState(saved);
  const opened = useRef(saved);
  const [isTried, setTried] = useState(false);
  const [isTokenShown, setTokenShown] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [values, setValues] = useState<LaunchValues>({});
  const [check, setCheck] = useState<ConditionCheck | null>(null);
  /** What the server takes for the fields that are left empty. */
  const [defaults, setDefaults] = useState<RuleDefaults>({});
  const [defaultTemplate, setDefaultTemplate] = useState('');
  const [defaultReply, setDefaultReply] = useState('');
  const [draft, setDraft] = useState(EMPTY_DRAFT);
  const [isSaveAsked, setSaveAsked] = useState(false);

  const { messageTemplate: template = '', condition, apiKey = '' } = rule.ruleDetails;
  const isReporting = isAutomatic(rule.ruleDetails);
  /** A saved token is never shown, and it stays until another one is typed. */
  const savedToken = isHidden(saved.ruleDetails.apiKey) ? saved.ruleDetails.apiKey : '';
  const checked = condition?.trim() && check?.condition === condition ? check : null;
  const isBeingChecked = Boolean(isReporting && condition?.trim() && !checked);
  const conditionProblem = checked?.preview?.conditionProblem || '';
  const attributeKeys = useMemo(
    () =>
      Object.keys(values)
        .filter((key) => key.startsWith(ATTRIBUTE))
        .map((key) => key.slice(ATTRIBUTE.length)),
    [values]
  );
  const comparedBy = rule.ruleDetails.comparedBy || defaults.comparedBy;
  /** One that is not known here is offered too: it stays in the rule until another is chosen. */
  const sendCases = Array.from(new Set([...Object.keys(SEND_CASES), saved.sendCase]));

  const findAllMistakes = () => ({
    ...findMistakes(rule, conditionProblem),
    ...(draft.key.trim() && { attributes: 'Type a value for the key, or clear the key' }),
  });
  const mistakes: { [field: string]: string } = isTried ? findAllMistakes() : {};
  const isDirty = JSON.stringify(rule) !== JSON.stringify(saved);
  /** The server sends as the saved rule says, and by its text when the shown one is empty. */
  const isSendable = (text: 'messageTemplate' | 'triageReply') =>
    getDelivery(rule.ruleDetails) === getDelivery(saved.ruleDetails) &&
    Boolean(rule.ruleDetails[text]?.trim() || !saved.ruleDetails[text]);
  const getSendableId = (text: 'messageTemplate' | 'triageReply') =>
    isSendable(text) ? String(saved.id || '') : '';

  const change = (changes: Partial<Rule>) => setRule((current) => ({ ...current, ...changes }));
  const changeDetails = (changes: RuleDetails) =>
    setRule((current) => ({ ...current, ruleDetails: { ...current.ruleDetails, ...changes } }));
  const changeTemplate = (messageTemplate: string) => changeDetails({ messageTemplate });

  /** ReportPortal wants one of its own choices in every rule; a condition stands beside the one that sends always. */
  const changeCase = (sendCase: string) => {
    const isOwn = sendCase === OWN_CONDITION;
    changeDetails({ condition: isOwn ? CONDITIONS[rule.sendCase] || '' : undefined });
    change({ sendCase: isOwn ? 'always' : sendCase });
  };

  const describeSending = () => {
    if (!isReporting) {
      return 'The message is sent only by hand. Switch this on to send it after launches too.';
    }
    if (!isTelegramOn) {
      return 'Nothing is sent by itself now: “Send messages about launches to Telegram” above the list of rules is off.';
    }
    return rule.enabled
      ? 'The message is sent when a launch is finished and its auto-analysis is over.'
      : 'The rule is off: switch it on in the list of rules, and the message is sent after launches.';
  };

  const describeCondition = () => {
    if (conditionProblem) {
      return `Not understood: ${conditionProblem}`;
    }
    if (!condition?.trim()) {
      return 'An empty condition is always met.';
    }
    if (!checked) {
      return 'It is being checked...';
    }
    if (!checked.preview) {
      return 'It could not be checked.';
    }
    if (!checked.launchId) {
      return 'It is understood.';
    }
    return `The launch of the preview ${checked.preview.isDue ? 'meets it' : 'does not meet it'}.`;
  };

  const save = () => {
    setTried(true);
    if (Object.keys(findAllMistakes()).length) {
      return;
    }
    if (saved.id && !isDirty) {
      onClose();
      return;
    }
    setBusy(true);
    setError('');
    onSave({
      ...rule,
      sendCase: condition === undefined ? rule.sendCase : 'always',
      ruleName: rule.ruleName.trim(),
      ruleDetails: {
        ...rule.ruleDetails,
        chatId: rule.ruleDetails.chatId?.trim(),
        apiKey: apiKey.trim(),
        comparedBy,
      },
    }).catch((reason) => {
      setError(describeError(reason));
      setBusy(false);
    });
  };

  /**
   * The rule of a colleague may take the place of the opened one. What cannot be seen here is that of the new one then:
   * whether it is on, and a token nobody has typed.
   */
  useEffect(() => {
    const before = opened.current.ruleDetails.apiKey;
    opened.current = saved;
    setRule((current) => {
      const { apiKey: typed } = current.ruleDetails;
      return {
        ...current,
        enabled: saved.enabled,
        ruleDetails: {
          ...current.ruleDetails,
          apiKey: typed === before ? saved.ruleDetails.apiKey : typed,
        },
      };
    });
  }, [saved]);

  /** A text left in a field is added when the field loses the focus, so the rule is saved after that is drawn. */
  useEffect(() => {
    if (isSaveAsked) {
      setSaveAsked(false);
      save();
    }
  }, [isSaveAsked]);

  return (
    <div className={styles.editor}>
      <div className={styles.column}>
        <h3 className={styles.title}>{saved.id ? saved.ruleName : 'New rule'}</h3>
        <label className={common.field} htmlFor="telegram-name">
          <span className={common.label}>Name</span>
          <input
            id="telegram-name"
            className={common.input}
            value={rule.ruleName}
            maxLength={NAME_LIMIT}
            onChange={({ target }) => change({ ruleName: target.value })}
          />
          {mistakes.ruleName && <span className={common.problem}>{mistakes.ruleName}</span>}
        </label>
        <div className={styles.pair}>
          <label className={common.field} htmlFor="telegram-chat">
            <span className={common.label}>Chat</span>
            <input
              id="telegram-chat"
              className={common.input}
              value={rule.ruleDetails.chatId || ''}
              onChange={({ target }) => changeDetails({ chatId: target.value })}
            />
            {mistakes.chatId && <span className={common.problem}>{mistakes.chatId}</span>}
          </label>
          <div className={common.field}>
            <label htmlFor="telegram-token">
              <span className={common.label}>Bot token</span>
              <input
                id="telegram-token"
                className={common.input}
                type={isTokenShown ? 'text' : 'password'}
                autoComplete="new-password"
                value={isHidden(apiKey) ? '' : apiKey}
                placeholder={savedToken && 'Saved; type to replace it'}
                onChange={({ target }) => changeDetails({ apiKey: target.value || savedToken })}
              />
            </label>
            {!isHidden(apiKey) && (
              <button
                type="button"
                className={common.link}
                onClick={() => setTokenShown(!isTokenShown)}
              >
                {isTokenShown ? 'Hide' : 'Show'}
              </button>
            )}
            {tokenSource && apiKey && apiKey === saved.ruleDetails.apiKey && (
              <p className={common.note}>Taken from the rule “{tokenSource}”</p>
            )}
            {mistakes.apiKey && <span className={common.problem}>{mistakes.apiKey}</span>}
          </div>
        </div>
        <div className={common.field}>
          <label className={styles.switch} htmlFor="telegram-automatic">
            <input
              id="telegram-automatic"
              type="checkbox"
              checked={isReporting}
              onChange={({ target }) => changeDetails({ automatic: target.checked || undefined })}
            />
            <span className={common.label}>Auto-report</span>
          </label>
          <p className={common.note}>{describeSending()}</p>
        </div>
        {isReporting && (
          <label className={common.field} htmlFor="telegram-case">
            <span className={common.label}>When to send</span>
            <select
              id="telegram-case"
              className={common.input}
              value={condition === undefined ? rule.sendCase : OWN_CONDITION}
              onChange={({ target }) => changeCase(target.value)}
            >
              {sendCases.map((value) => (
                <option key={value} value={value}>
                  {describeCase(value)}
                </option>
              ))}
              <option value={OWN_CONDITION}>By a condition of my own</option>
            </select>
          </label>
        )}
        {isReporting && condition !== undefined && (
          <KeyedText
            lib={lib}
            id="telegram-condition"
            label="Condition"
            text={condition}
            placeholder="{passingRate} < 95 or {newFailures} > 0"
            className={styles.condition}
            values={values}
            defectTypes={defectTypes}
            isListed={false}
            onChange={(text) => changeDetails({ condition: text })}
          >
            <p className={`${common.hint} ${conditionProblem ? common.problem : ''}`}>
              {describeCondition()}
            </p>
            <p className={common.hint}>
              Type <code>{'{'}</code> to find a value. <code>10%</code> beside a number of tests is
              a part of all of them. In <code>{'{attributes.branch} = release/*'}</code> the star is
              any text. <code>and</code>, <code>or</code>, <code>not</code>, <code>+ - * /</code>{' '}
              and brackets work too.
            </p>
          </KeyedText>
        )}
        <div className={common.field}>
          <ChipsInput
            lib={lib}
            id="telegram-launches"
            label="Launches"
            values={rule.launchNames}
            options={launchNames}
            search={null}
            isDisabled={false}
            placeholder={
              rule.launchNames.length ? 'Add a name' : 'All launches; add a name to limit'
            }
            onChange={(names) => change({ launchNames: names })}
          />
        </div>
        <div className={common.field}>
          <AttributesInput
            lib={lib}
            utils={utils}
            project={project}
            attributes={rule.attributes}
            keys={attributeKeys}
            draft={draft}
            onDraft={setDraft}
            onChange={(attributes) => change({ attributes })}
          />
          {mistakes.attributes && <span className={common.problem}>{mistakes.attributes}</span>}
          {rule.attributes.length > 1 && (
            <select
              aria-label="How attributes are matched"
              className={`${common.input} ${styles.operator}`}
              value={rule.attributesOperator}
              onChange={({ target }) => change({ attributesOperator: target.value })}
            >
              <option value="AND">The launch has all of them</option>
              <option value="OR">The launch has any of them</option>
            </select>
          )}
        </div>
        <KeyedText
          lib={lib}
          id="telegram-template"
          label="Message template"
          text={template}
          placeholder="Leave empty for the default message"
          className={styles.template}
          values={values}
          defectTypes={defectTypes}
          isListed
          onChange={changeTemplate}
        >
          <SampleButtons
            lib={lib}
            template={template}
            samples={getSamples(values, comparedBy || [], defaultTemplate)}
            onChange={changeTemplate}
          />
          <p className={common.hint}>
            Type <code>{'{'}</code> and a part of a name to find a value, Enter takes the first one.{' '}
            <code>{'{fixed?}'}</code> hides its line when the value is empty or 0,{' '}
            <code>{'[, fixed {fixed?}]'}</code> only the text in the brackets.{' '}
            <code>{'{startTime|dd.MM HH:mm Europe/Berlin}'}</code>, <code>{'{duration|H:mm}'}</code>
            , <code>{'{newFailures.list|20}'}</code>, <code>{'{status|PASSED=🟢|*=🔴}'}</code> say
            how to write it.
          </p>
        </KeyedText>
        <TriageSettings
          lib={lib}
          details={rule.ruleDetails}
          values={values}
          defectTypes={defectTypes}
          defaultReply={defaultReply}
          onChange={changeDetails}
        />
        <MoreSettings
          lib={lib}
          utils={utils}
          project={project}
          details={rule.ruleDetails}
          defaults={defaults}
          attributeKeys={attributeKeys}
          onChange={changeDetails}
        />
        {mistakes.condition && <p className={common.problem}>The condition is not understood</p>}
        {error && (
          <p role="alert" className={common.problem}>
            {error}
          </p>
        )}
        <button
          type="button"
          className={`${common.button} ${common.primary}`}
          disabled={busy || isBeingChecked}
          onMouseDown={keepInPlace}
          onClick={({ currentTarget }) => {
            currentTarget.focus();
            setSaveAsked(true);
          }}
        >
          {saved.id ? 'Save' : 'Create'}
        </button>
        <button
          type="button"
          className={common.button}
          disabled={busy}
          onMouseDown={keepInPlace}
          onClick={onClose}
        >
          {isDirty ? 'Discard changes' : 'Back to the rules'}
        </button>
      </div>
      <div className={`${styles.column} ${styles.preview}`}>
        <LivePreview
          lib={lib}
          utils={utils}
          project={project}
          rule={rule}
          ruleId={getSendableId('messageTemplate')}
          onPreview={(preview, launchId, asked) => {
            setCheck({ condition: asked.condition || '', launchId, preview });
            setValues((known) => preview?.values || known);
            setDefaultTemplate((known) => preview?.defaultTemplate || known);
            setDefaultReply((known) => preview?.defaultReply || known);
            /** Only what the rule left to the server is its default; the rest are the own settings of the rule. */
            setDefaults((known) => ({
              ...known,
              ...Object.fromEntries(
                Object.entries(preview?.settings || {}).filter(
                  ([name]) => asked[name as keyof RuleDefaults] === undefined
                )
              ),
            }));
          }}
        >
          {(launchId) => (
            <>
              {!getSendableId('messageTemplate') && (
                <p className={common.note}>Save the rule to send this message to its chat.</p>
              )}
              {hasTriage(rule.ruleDetails) && launchId && (
                <div className={common.answer}>
                  <span className={common.label}>The reply after the triage</span>
                  <MessagePreview
                    lib={lib}
                    utils={utils}
                    project={project}
                    details={rule.ruleDetails}
                    launchId={launchId}
                    ruleId={getSendableId('triageReply')}
                    isReply
                    onPreview={null}
                  />
                </div>
              )}
            </>
          )}
        </LivePreview>
      </div>
    </div>
  );
};
