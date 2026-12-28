import { checkCondition, fetchRules } from '../common/api';
import common from '../common/common.scss';
import { ExtensionProps, Rule } from '../common/types';
import { describeError } from '../common/utils';
import { RuleEditor } from './ruleEditor';
import { copyRule, createRule, describeRule, findMistakes } from './rules';
import styles from './settings.scss';

const ALL_NOTIFICATIONS = 'notifications.enabled';
const TELEGRAM_NOTIFICATIONS = 'notifications.telegram.enabled';

/**
 * All the settings of Telegram in a project: the switch, the rules and the messages. The Notifications page of ReportPortal
 * has the same switch and rules, but a rule added there lacks the bot token, and a condition is not checked there.
 */
export const Settings = ({ lib, selectors, actions, utils }: ExtensionProps) => {
  const { useEffect, useState } = lib.React;
  const { fetch, URLS } = utils;
  const dispatch = lib.useDispatch();
  const project = lib.useSelector(selectors.projectIdSelector);
  const switches = lib.useSelector(selectors.projectAttributesSelector);
  const projectRole = lib.useSelector(selectors.activeProjectRoleSelector);
  const isAdmin = lib.useSelector(selectors.isAdminSelector);
  const defectTypes = lib.useSelector(selectors.defectTypesSelector);

  const [rules, setRules] = useState<Rule[] | null>(null);
  /** Why conditions of the rules are not understood, by the condition. */
  const [problems, setProblems] = useState<{ [condition: string]: string }>({});
  const [launchNames, setLaunchNames] = useState<string[]>([]);
  const [edited, setEdited] = useState<Rule | null>(null);
  const [deletedId, setDeletedId] = useState<number | undefined>();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  const isReadOnly = !isAdmin && projectRole !== 'PROJECT_MANAGER';
  const isSwitchedOn = (name: string) => String(switches[name]) === 'true';
  const isTelegramOn = isSwitchedOn(ALL_NOTIFICATIONS) && isSwitchedOn(TELEGRAM_NOTIFICATIONS);

  const loadRules = () => fetchRules(utils, project).then(setRules);

  const run = (action: () => Promise<unknown>) => {
    setBusy(true);
    setError('');
    action()
      .catch((reason) => setError(describeError(reason)))
      .finally(() => setBusy(false));
  };

  useEffect(() => {
    setRules(null);
    setProblems({});
    setEdited(null);
    run(loadRules);
    fetch<string[]>(URLS.launchesExistingNames(project))
      .then(setLaunchNames)
      .catch(() => setLaunchNames([]));
  }, [project]);

  useEffect(() => {
    let outdated = false;
    new Set(rules?.map(({ ruleDetails }) => ruleDetails.condition || '')).forEach((condition) => {
      if (condition) {
        checkCondition(utils, project, condition)
          .then((problem) => {
            if (!outdated) {
              setProblems((known) => ({ ...known, [condition]: problem }));
            }
          })
          .catch(() => {});
      }
    });
    return () => {
      outdated = true;
    };
  }, [rules]);

  const describeProblem = ({ ruleDetails: { condition = '' } }: Rule) =>
    problems[condition] &&
    `The condition is not understood, so the rule sends always: ${problems[condition]}`;

  const switchTelegram = (isOn: boolean) =>
    run(async () => {
      const attributes = {
        [TELEGRAM_NOTIFICATIONS]: String(isOn),
        ...(isOn && { [ALL_NOTIFICATIONS]: 'true' }),
      };
      const changes = { configuration: { attributes } };
      await fetch(URLS.projectByName(project), { method: 'put', data: changes });
      dispatch(actions.updateConfigurationAttributesAction(changes));
    });

  const saveRule = async (rule: Rule) => {
    await fetch(URLS.notification(project), { method: rule.id ? 'put' : 'post', data: rule });
    await loadRules();
  };

  const deleteRule = (id: number) =>
    run(async () => {
      await fetch(URLS.notificationById(project, id), { method: 'delete' });
      setDeletedId(undefined);
      await loadRules();
    });

  if (edited) {
    return (
      <RuleEditor
        lib={lib}
        utils={utils}
        project={project}
        saved={edited}
        launchNames={launchNames}
        defectTypes={defectTypes}
        onSave={(rule) => saveRule(rule).then(() => setEdited(null))}
        onClose={() => setEdited(null)}
      />
    );
  }

  return (
    <div className={styles.settings}>
      <label className={styles.switch} htmlFor="telegram-switch">
        <input
          id="telegram-switch"
          type="checkbox"
          checked={isTelegramOn}
          disabled={busy || isReadOnly}
          onChange={({ target }) => switchTelegram(target.checked)}
        />
        <span className={common.label}>Send messages about launches to Telegram</span>
      </label>
      <p className={common.note}>
        A message is sent when a launch is finished and its auto-analysis is over. A report can also
        be sent by hand: from a rule here or from the list of launches.
      </p>
      {error && <p className={common.problem}>{error}</p>}
      {rules?.length === 0 && (
        <p>There are no rules yet: add one to choose a chat and a message.</p>
      )}
      {rules?.map((rule) => (
        <div key={rule.id} className={styles.rule}>
          <input
            type="checkbox"
            aria-label={`Rule ${rule.ruleName} is active`}
            checked={rule.enabled}
            disabled={busy || isReadOnly}
            onChange={({ target }) => run(() => saveRule({ ...rule, enabled: target.checked }))}
          />
          <div className={styles.about}>
            <div className={common.label}>{rule.ruleName}</div>
            <div>{describeRule(rule)}</div>
            {Object.values(findMistakes(rule, describeProblem(rule) || '')).map((mistake) => (
              <div key={mistake} className={common.problem}>
                {mistake}
              </div>
            ))}
          </div>
          {!isReadOnly && deletedId !== rule.id && (
            <>
              <button type="button" className={styles.link} onClick={() => setEdited(rule)}>
                Edit
              </button>
              <button
                type="button"
                className={styles.link}
                onClick={() => setEdited(copyRule(rule))}
              >
                Copy
              </button>
              <button type="button" className={styles.link} onClick={() => setDeletedId(rule.id)}>
                Delete
              </button>
            </>
          )}
          {!isReadOnly && deletedId === rule.id && (
            <>
              <span>Delete the rule?</span>
              <button
                type="button"
                className={`${styles.link} ${common.problem}`}
                disabled={busy}
                onClick={() => deleteRule(rule.id as number)}
              >
                Delete
              </button>
              <button type="button" className={styles.link} onClick={() => setDeletedId(undefined)}>
                Keep
              </button>
            </>
          )}
        </div>
      ))}
      {rules && !isReadOnly && (
        <button
          type="button"
          className={`${common.button} ${common.primary} ${styles.add}`}
          onClick={() => setEdited(createRule(rules))}
        >
          Add a rule
        </button>
      )}
    </div>
  );
};
