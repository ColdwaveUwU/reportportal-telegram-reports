import common from '../common/common.scss';
import { LivePreview } from '../common/livePreview';
import { PlaceholderNames } from '../common/placeholderNames';
import { SampleButtons } from '../common/sampleButtons';
import { ExtensionProps, Rule } from '../common/types';
import { describeError } from '../common/utils';
import { ChipsInput } from './chipsInput';
import { findMistakes, formatAttribute, isLaunchOfRule, parseAttribute, SEND_CASES } from './rules';
import styles from './settings.scss';

interface RuleEditorProps {
  lib: ExtensionProps['lib'];
  utils: ExtensionProps['utils'];
  project: string;
  saved: Rule;
  launchNames: string[];
  onSave: (rule: Rule) => Promise<void>;
  onClose: () => void;
}

/** Everything a rule has - the chat, when to send, the message - with the message of a launch beside it. */
export const RuleEditor = ({
  lib,
  utils,
  project,
  saved,
  launchNames,
  onSave,
  onClose,
}: RuleEditorProps) => {
  const { useRef, useState } = lib.React;
  const [rule, setRule] = useState(saved);
  const [isChecked, setChecked] = useState(false);
  const [isTokenShown, setTokenShown] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const textArea = useRef<HTMLTextAreaElement>(null);

  const mistakes = isChecked ? findMistakes(rule) : {};
  const template = rule.ruleDetails.messageTemplate || '';
  const isDirty = JSON.stringify(rule) !== JSON.stringify(saved);
  /** The server sends to the saved chat, and by the saved template when the shown one is empty. */
  const isSendable =
    rule.ruleDetails.chatId === saved.ruleDetails.chatId &&
    rule.ruleDetails.apiKey === saved.ruleDetails.apiKey &&
    Boolean(template.trim() || !saved.ruleDetails.messageTemplate);

  const change = (changes: Partial<Rule>) => setRule((current) => ({ ...current, ...changes }));
  const changeDetails = (changes: Rule['ruleDetails']) =>
    setRule((current) => ({ ...current, ruleDetails: { ...current.ruleDetails, ...changes } }));

  const save = () => {
    setChecked(true);
    if (Object.keys(findMistakes(rule)).length) {
      return;
    }
    setBusy(true);
    setError('');
    onSave({
      ...rule,
      ruleName: rule.ruleName.trim(),
      ruleDetails: {
        ...rule.ruleDetails,
        chatId: rule.ruleDetails.chatId?.trim(),
        apiKey: rule.ruleDetails.apiKey?.trim(),
      },
    }).catch((reason) => {
      setError(describeError(reason));
      setBusy(false);
    });
  };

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
            maxLength={55}
            onChange={({ target }) => change({ ruleName: target.value })}
          />
          {mistakes.ruleName && <span className={common.problem}>{mistakes.ruleName}</span>}
        </label>
        <div className={styles.pair}>
          <label className={common.field} htmlFor="telegram-chat">
            <span className={common.label}>Chat id</span>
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
                value={rule.ruleDetails.apiKey || ''}
                onChange={({ target }) => changeDetails({ apiKey: target.value })}
              />
            </label>
            <button
              type="button"
              className={styles.link}
              onClick={() => setTokenShown(!isTokenShown)}
            >
              {isTokenShown ? 'Hide' : 'Show'}
            </button>
            {mistakes.apiKey && <span className={common.problem}>{mistakes.apiKey}</span>}
          </div>
        </div>
        <label className={common.field} htmlFor="telegram-case">
          <span className={common.label}>When to send</span>
          <select
            id="telegram-case"
            className={common.input}
            value={rule.sendCase}
            onChange={({ target }) => change({ sendCase: target.value })}
          >
            {Object.entries(SEND_CASES).map(([value, label]) => (
              <option key={value} value={value}>
                {label}
              </option>
            ))}
          </select>
        </label>
        <div className={common.field}>
          <ChipsInput
            lib={lib}
            id="telegram-launches"
            label="Launches"
            values={rule.launchNames}
            options={launchNames}
            placeholder={
              rule.launchNames.length ? 'Add a name' : 'All launches; add a name to limit'
            }
            onChange={(names) => change({ launchNames: names })}
          />
        </div>
        <div className={common.field}>
          <ChipsInput
            lib={lib}
            id="telegram-attributes"
            label="Launch attributes"
            values={rule.attributes.map(formatAttribute)}
            options={[]}
            placeholder="Any; add key:value to limit, such as platform:linux"
            onChange={(texts) => change({ attributes: texts.map(parseAttribute) })}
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
        <label className={common.field} htmlFor="telegram-template">
          <span className={common.label}>Message template</span>
          <textarea
            id="telegram-template"
            ref={textArea}
            className={`${common.input} ${styles.template}`}
            value={template}
            placeholder="Leave empty for the default message"
            spellCheck={false}
            onChange={({ target }) => changeDetails({ messageTemplate: target.value })}
          />
        </label>
        <SampleButtons
          lib={lib}
          template={template}
          onChange={(messageTemplate) => changeDetails({ messageTemplate })}
        />
        <PlaceholderNames
          template={template}
          getTextArea={() => textArea.current}
          onChange={(messageTemplate) => changeDetails({ messageTemplate })}
        />
        {error && <p className={common.problem}>{error}</p>}
        <button
          type="button"
          className={`${common.button} ${common.primary}`}
          disabled={busy || (Boolean(saved.id) && !isDirty)}
          onClick={save}
        >
          {saved.id ? 'Save' : 'Create'}
        </button>
        <button type="button" className={common.button} disabled={busy} onClick={onClose}>
          {isDirty ? 'Discard changes' : 'Back to the rules'}
        </button>
      </div>
      <div className={`${styles.column} ${styles.preview}`}>
        <LivePreview
          lib={lib}
          utils={utils}
          project={project}
          template={template}
          launchName={rule.launchNames[0] || ''}
          isFitting={(launch) => isLaunchOfRule(rule, launch)}
          ruleId={isSendable ? String(saved.id || '') : ''}
        />
        {!(saved.id && isSendable) && (
          <p className={common.note}>Save the rule to send this message to its chat.</p>
        )}
      </div>
    </div>
  );
};
