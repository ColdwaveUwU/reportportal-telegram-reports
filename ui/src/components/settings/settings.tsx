import { changeRule, checkCondition, fetchRules, hideSecrets, showChats } from '../common/api';
import common from '../common/common.scss';
import { useRights } from '../common/rights';
import { ExtensionProps, Rule } from '../common/types';
import { describeError } from '../common/utils';
import { RuleEditor } from './ruleEditor';
import {
  copyRule,
  createRule,
  describeRule,
  findMistakes,
  findRule,
  findTokenSource,
  findTwin,
  isAutomatic,
  isSameRule,
  switchAutomatic,
  useSendCases,
} from './rules';
import styles from './settings.scss';

const ALL_NOTIFICATIONS = 'notifications.enabled';
const TELEGRAM_NOTIFICATIONS = 'notifications.telegram.enabled';

/** A rule in the form, as it was read, with the name of the rule its bot token comes from. */
interface Edited {
  rule: Rule;
  /** The same rule with the encrypted chat; none for a rule that is not saved yet. */
  read: Rule | null;
  tokenSource: string;
}

const ProjectSettings = ({
  lib,
  selectors,
  actions,
  utils,
  project,
}: ExtensionProps & { project: string }) => {
  const { useEffect, useRef, useState } = lib.React;
  const { fetch, URLS } = utils;
  const dispatch = lib.useDispatch();
  const switches = lib.useSelector(selectors.projectAttributesSelector);
  const { canEdit, canSend } = useRights({ lib, selectors });
  const describeCase = useSendCases(lib);
  const defectTypes = lib.useSelector(selectors.defectTypesSelector);

  const [rules, setRules] = useState<Rule[] | null>(null);
  /** Why conditions of the rules are not understood, by the condition. */
  const [problems, setProblems] = useState<{ [condition: string]: string }>({});
  const asked = useRef(new Set<string>());
  const [launchNames, setLaunchNames] = useState<string[]>([]);
  const [edited, setEdited] = useState<Edited | null>(null);
  const [deletedId, setDeletedId] = useState<number | undefined>();
  /** Whether the user is asked to switch on the notifications of the whole project. */
  const [isAsked, setAsked] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  const areAllOn = String(switches[ALL_NOTIFICATIONS]) === 'true';
  /** A project whose switch was never touched has no such attribute, and the server sends for it. */
  const isTelegramOn = areAllOn && String(switches[TELEGRAM_NOTIFICATIONS] ?? 'true') === 'true';

  /** Those who only see the rules have no use for the chats, and the server would not show them. */
  const withChats = async (found: Rule[]) => (canEdit ? showChats(utils, project, found) : found);

  /** The list is of use without the chats too, so it does not wait for them. */
  const drawRules = async (found: Rule[]) => {
    setRules(found);
    setRules(await withChats(found));
  };
  const loadRules = () => fetchRules(utils, project).then(drawRules);

  /** What has been done stays done when only the list cannot be read after it. */
  const reloadRules = (done: string) =>
    fetchRules(utils, project)
      .catch((reason) => {
        throw new Error(`${done}, but the list below is not up to date: ${describeError(reason)}`);
      })
      .then(drawRules);

  /** Meanwhile the checkboxes only look disabled and do nothing: a disabled one would lose the focus of the keyboard. */
  const run = (action: () => Promise<unknown>) => {
    setBusy(true);
    setError('');
    action()
      .catch((reason) => setError(describeError(reason)))
      .finally(() => setBusy(false));
  };

  useEffect(() => {
    run(loadRules);
    fetch<string[]>(URLS.launchesExistingNames(project))
      .then(setLaunchNames)
      .catch(() => setLaunchNames([]));
  }, []);

  /** Every condition is checked once; one that has got no answer is checked again when the rules are read again. */
  useEffect(() => {
    rules?.forEach(({ ruleDetails: { condition } }) => {
      if (condition && !asked.current.has(condition)) {
        asked.current.add(condition);
        checkCondition(utils, project, condition)
          .then((problem) => setProblems((known) => ({ ...known, [condition]: problem })))
          .catch(() => asked.current.delete(condition));
      }
    });
  }, [rules]);

  const describeProblem = ({ ruleDetails: { condition = '' } }: Rule) =>
    problems[condition] &&
    `The condition is not understood, so the rule sends always: ${problems[condition]}`;

  const switchTelegram = (isOn: boolean) => {
    setAsked(false);
    run(async () => {
      const attributes = {
        [TELEGRAM_NOTIFICATIONS]: String(isOn),
        ...(isOn && !areAllOn && { [ALL_NOTIFICATIONS]: 'true' }),
      };
      const changes = { configuration: { attributes } };
      await fetch(URLS.projectByName(project), { method: 'put', data: changes });
      dispatch(actions.updateConfigurationAttributesAction(changes));
    });
  };

  /**
   * What is switched is shown at once, and then what ReportPortal has: a request of its own that was open meanwhile writes
   * the rules back as they were.
   */
  const switchRule = async (id: number | undefined, change: (rule: Rule) => Rule) => {
    setRules(await changeRule(utils, project, id, change));
    await loadRules();
  };

  /** A condition that is not understood sends always, so a rule that has one by now is corrected first. */
  const switchReport = async (id: number | undefined, isOn: boolean) => {
    const current = isOn && findRule(await fetchRules(utils, project), id);
    const condition = current && current.ruleDetails.condition;
    const problem = condition && (await checkCondition(utils, project, condition));
    if (problem) {
      throw new Error(
        `Auto-report is not switched on, the condition is not understood: ${problem}. Edit the rule to switch it on there and correct the condition`
      );
    }
    await switchRule(id, (rule) => switchAutomatic(rule, isOn));
  };

  /** Opens the form over the rules as they are now: a colleague may have edited them after the list was read. */
  const open = (choose: (current: Rule[], found: Rule[]) => Edited) =>
    run(async () => {
      const found = await fetchRules(utils, project);
      const current = await withChats(found);
      setRules(current);
      setEdited(choose(current, found));
    });

  /**
   * A rule that has been changed since it was opened is replaced only when the user knows it and saves again. That is
   * looked at last, so that little can happen between it and the saving.
   */
  const saveRule = async (rule: Rule) => {
    /** Two that were alike before may be saved: with another token, for one. */
    const twin = findTwin(rules || [], rule);
    if (twin && !(rule.id && findTwin([twin], edited?.rule || rule))) {
      throw new Error(
        `The rule “${twin.ruleName}” sends the same to this chat already: change the chat, the launches or the message`
      );
    }
    const data = await hideSecrets(utils, project, rule);
    if (edited?.read) {
      const read = findRule(await fetchRules(utils, project), rule.id);
      /** Saved again without a change, a chat is encrypted in another way. */
      const [current] = isSameRule(read, edited.read) ? [edited.rule] : await withChats([read]);
      if (!isSameRule(current, edited.rule)) {
        setEdited({ ...edited, rule: current, read });
        throw new Error(
          'The rule has changed since you opened it. Save again to put yours in its place, or discard your changes and open the new one'
        );
      }
    }
    await fetch(URLS.notification(project), { method: rule.id ? 'put' : 'post', data });
    setEdited(null);
    run(() => reloadRules('The rule is saved'));
  };

  const deleteRule = (id: number) =>
    run(async () => {
      await fetch(URLS.notificationById(project, id), { method: 'delete' });
      setDeletedId(undefined);
      await reloadRules('The rule is deleted');
    });

  if (edited) {
    return (
      <RuleEditor
        lib={lib}
        utils={utils}
        project={project}
        saved={edited.rule}
        tokenSource={edited.tokenSource}
        launchNames={launchNames}
        defectTypes={defectTypes}
        isTelegramOn={isTelegramOn}
        onSave={saveRule}
        onClose={() => setEdited(null)}
      />
    );
  }

  const addRule = () =>
    open((current) => {
      const source = findTokenSource(current);
      return { rule: createRule(source), read: null, tokenSource: source?.ruleName || '' };
    });

  const editRule = (id: number | undefined) =>
    open((current, found) => ({
      rule: findRule(current, id),
      read: findRule(found, id),
      tokenSource: '',
    }));

  const addCopy = (id: number | undefined) =>
    open((current) => {
      const source = findRule(current, id);
      return { rule: copyRule(source), read: null, tokenSource: source.ruleName };
    });

  return (
    <div className={styles.settings}>
      <label className={styles.switch} htmlFor="telegram-switch">
        <input
          id="telegram-switch"
          type="checkbox"
          checked={isTelegramOn}
          disabled={!canEdit}
          aria-disabled={busy}
          onChange={({ target: { checked } }) =>
            !busy && (checked && !areAllOn ? setAsked(true) : switchTelegram(checked))
          }
        />
        <span className={common.label}>Send messages about launches to Telegram</span>
      </label>
      {isAsked && (
        <div role="alert" className={styles.warning}>
          All the notifications of this project are switched off. Telegram works only together with
          them, so the others that have rules, such as e-mail, will be sent again too.
          <div className={common.note}>
            <button
              type="button"
              className={`${common.button} ${common.primary}`}
              onClick={() => switchTelegram(true)}
            >
              Switch all on
            </button>
            <button type="button" className={common.button} onClick={() => setAsked(false)}>
              Leave off
            </button>
          </div>
        </div>
      )}
      <p className={common.note}>
        A rule with Auto-report is sent when a launch is finished and its auto-analysis is over.
        {canSend &&
          ` Any rule can also be sent by hand${
            canEdit ? ': from its form here or' : ''
          } from the list of launches.`}
      </p>
      {error && (
        <p role="alert" className={common.problem}>
          {error}
        </p>
      )}
      {rules?.length === 0 && (
        <p>There are no rules yet: add one to choose a chat and a message.</p>
      )}
      {rules?.map((rule) => (
        <div key={rule.id} className={styles.rule}>
          <input
            type="checkbox"
            aria-label={`Rule ${rule.ruleName} is active`}
            checked={rule.enabled}
            disabled={!canEdit}
            aria-disabled={busy}
            onChange={({ target: { checked } }) =>
              !busy &&
              run(() => switchRule(rule.id, (current) => ({ ...current, enabled: checked })))
            }
          />
          <div className={styles.about}>
            <div className={common.label}>{rule.ruleName}</div>
            <div>{describeRule(rule, describeCase)}</div>
            {Object.values(findMistakes(rule, describeProblem(rule) || '')).map((mistake) => (
              <div key={mistake} className={common.problem}>
                {mistake}
              </div>
            ))}
          </div>
          <label className={styles.switch} htmlFor={`telegram-automatic-${rule.id}`}>
            <input
              id={`telegram-automatic-${rule.id}`}
              type="checkbox"
              aria-label={`Auto-report of the rule ${rule.ruleName}`}
              checked={isAutomatic(rule.ruleDetails)}
              disabled={!canEdit || !rule.enabled}
              aria-disabled={busy}
              onChange={({ target: { checked } }) =>
                !busy && run(() => switchReport(rule.id, checked))
              }
            />
            <span>Auto-report</span>
          </label>
          {canEdit && deletedId !== rule.id && (
            <>
              <button
                type="button"
                className={common.link}
                disabled={busy}
                onClick={() => editRule(rule.id)}
              >
                Edit
              </button>
              <button
                type="button"
                className={common.link}
                disabled={busy}
                onClick={() => addCopy(rule.id)}
              >
                Copy
              </button>
              <button
                type="button"
                className={common.link}
                disabled={busy}
                onClick={() => setDeletedId(rule.id)}
              >
                Delete
              </button>
            </>
          )}
          {canEdit && deletedId === rule.id && (
            <>
              <span>Delete the rule?</span>
              <button
                type="button"
                className={`${common.link} ${common.problem}`}
                disabled={busy}
                onClick={() => deleteRule(rule.id as number)}
              >
                Delete
              </button>
              <button type="button" className={common.link} onClick={() => setDeletedId(undefined)}>
                Keep
              </button>
            </>
          )}
        </div>
      ))}
      {rules && canEdit && (
        <button
          type="button"
          className={`${common.button} ${common.primary} ${styles.add}`}
          disabled={busy}
          onClick={addRule}
        >
          Add a rule
        </button>
      )}
    </div>
  );
};

/**
 * All the settings of Telegram in a project: the switch, the rules and the messages. The Notifications page of ReportPortal
 * has the same switch and rules, but a rule added there lacks the bot token, and a condition is not checked there.
 */
export const Settings = ({ lib, selectors, actions, utils }: ExtensionProps) => {
  const project = lib.useSelector(selectors.projectIdSelector);
  /** Another project starts anew, so an answer that comes late cannot get into it. */
  return (
    <ProjectSettings
      key={project}
      lib={lib}
      selectors={selectors}
      actions={actions}
      utils={utils}
      project={project}
    />
  );
};
