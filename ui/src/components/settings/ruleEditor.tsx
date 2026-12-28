import common from '../common/common.scss';
import { KeyedText } from '../common/keyedText';
import { LivePreview } from '../common/livePreview';
import { SampleButtons } from '../common/sampleButtons';
import {
  DefectTypes,
  ExtensionProps,
  LaunchValues,
  Preview,
  Rule,
  RuleDetails,
} from '../common/types';
import { describeError } from '../common/utils';
import { ChipsInput } from './chipsInput';
import { MoreSettings } from './moreSettings';
import {
  CONDITIONS,
  findMistakes,
  formatAttribute,
  isLaunchOfRule,
  parseAttribute,
  SEND_CASES,
} from './rules';
import styles from './settings.scss';

const OWN_CONDITION = 'condition';

/** What the server said about a condition; nothing when it did not answer. The launch is empty when there is none. */
interface ConditionCheck {
  condition: string;
  launchId: string;
  preview: Preview | null;
}

/** What a message is sent with besides its text and the time to send it. */
const getDelivery = ({ messageTemplate, condition, ...delivery }: RuleDetails) =>
  JSON.stringify(delivery);

interface RuleEditorProps {
  lib: ExtensionProps['lib'];
  utils: ExtensionProps['utils'];
  project: string;
  saved: Rule;
  launchNames: string[];
  defectTypes: DefectTypes;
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
  defectTypes,
  onSave,
  onClose,
}: RuleEditorProps) => {
  const { useState } = lib.React;
  const [rule, setRule] = useState(saved);
  const [isTried, setTried] = useState(false);
  const [isTokenShown, setTokenShown] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [values, setValues] = useState<LaunchValues>({});
  const [check, setCheck] = useState<ConditionCheck | null>(null);

  const { messageTemplate: template = '', condition } = rule.ruleDetails;
  const checked = condition?.trim() && check?.condition === condition ? check : null;
  const isBeingChecked = Boolean(condition?.trim() && !checked);
  const conditionProblem = checked?.preview?.conditionProblem || '';
  const mistakes = isTried ? findMistakes(rule, conditionProblem) : {};
  const isDirty = JSON.stringify(rule) !== JSON.stringify(saved);
  /** The server sends as the saved rule says, and by its template when the shown one is empty. */
  const isSendable =
    getDelivery(rule.ruleDetails) === getDelivery(saved.ruleDetails) &&
    Boolean(template.trim() || !saved.ruleDetails.messageTemplate);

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
    if (Object.keys(findMistakes(rule, conditionProblem)).length) {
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
            value={condition === undefined ? rule.sendCase : OWN_CONDITION}
            onChange={({ target }) => changeCase(target.value)}
          >
            {Object.entries(SEND_CASES).map(([value, label]) => (
              <option key={value} value={value}>
                {label}
              </option>
            ))}
            <option value={OWN_CONDITION}>By a condition of my own</option>
          </select>
        </label>
        {condition !== undefined && (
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
          <SampleButtons lib={lib} template={template} values={values} onChange={changeTemplate} />
          <p className={common.hint}>
            Type <code>{'{'}</code> and a part of a name to find a value, Enter takes the first one.{' '}
            <code>{'{fixed?}'}</code> hides its line when the value is empty or 0,{' '}
            <code>{'[, fixed {fixed?}]'}</code> only the text in the brackets.{' '}
            <code>{'{startTime|dd.MM HH:mm Europe/Berlin}'}</code>, <code>{'{duration|H:mm}'}</code>
            , <code>{'{newFailures.list|20}'}</code>, <code>{'{status|PASSED=🟢|*=🔴}'}</code> say
            how to write it.
          </p>
        </KeyedText>
        <MoreSettings
          lib={lib}
          details={rule.ruleDetails}
          values={values}
          onChange={changeDetails}
        />
        {mistakes.condition && <p className={common.problem}>The condition is not understood</p>}
        {error && <p className={common.problem}>{error}</p>}
        <button
          type="button"
          className={`${common.button} ${common.primary}`}
          disabled={busy || isBeingChecked || (Boolean(saved.id) && !isDirty)}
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
          details={rule.ruleDetails}
          launchName={rule.launchNames[0] || ''}
          isFitting={(launch) => isLaunchOfRule(rule, launch)}
          ruleId={isSendable ? String(saved.id || '') : ''}
          onPreview={(preview, launchId, askedCondition) => {
            setCheck({ condition: askedCondition, launchId, preview });
            setValues((known) => preview?.values || known);
          }}
        />
        {!(saved.id && isSendable) && (
          <p className={common.note}>Save the rule to send this message to its chat.</p>
        )}
      </div>
    </div>
  );
};
