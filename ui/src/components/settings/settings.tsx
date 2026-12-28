import { checkCondition, fetchRules, switchRule } from '../common/api';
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
  isSameRule,
  useSendCases,
} from './rules';
import styles from './settings.scss';

const ALL_NOTIFICATIONS = 'notifications.enabled';
const TELEGRAM_NOTIFICATIONS = 'notifications.telegram.enabled';

/** A rule in the form, with the name of the rule its bot token comes from. */
interface Edited {
  rule: Rule;
  tokenSource: string;
}

const ProjectSettings = ({
  lib,
  selectors,
  actions,
  utils,
  project,
}: ExtensionProps & { project: string }) => {
  const { useEffect, useState } = lib.React;
  const { fetch, URLS } = utils;
  const dispatch = lib.useDispatch();
  const switches = lib.useSelector(selectors.projectAttributesSelector);
  const { canEdit } = useRights({ lib, selectors });
  const describeCase = useSendCases(lib);
  const defectTypes = lib.useSelector(selectors.defectTypesSelector);

  const [rules, setRules] = useState<Rule[] | null>(null);
  /** Why conditions of the rules are not understood, by the condition. */
  const [problems, setProblems] = useState<{ [condition: string]: string }>({});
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

  const loadRules = () => fetchRules(utils, project).then(setRules);

  /** What has been done stays done when only the list cannot be read after it. */
  const reloadRules = (done: string) =>
    loadRules().catch((reason) => {
      throw new Error(`${done}, but the list below is not up to date: ${describeError(reason)}`);
    });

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

  useEffect(() => {
    let outdated = false;
    new Set(rules?.map(({ ruleDetails }) => ruleDetails.condition || '')).forEach((condition) => {
      if (condition && problems[condition] === undefined) {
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

  /** Opens the form over the rules as they are now: a colleague may have edited them after the list was read. */
  const open = (choose: (current: Rule[]) => Edited) =>
    run(async () => {
      const current = await fetchRules(utils, project);
      setRules(current);
      setEdited(choose(current));
    });

  /** A rule that has been changed since it was opened is replaced only when the user knows it and saves again. */
  const saveRule = async (rule: Rule) => {
    if (edited && rule.id) {
      const current = findRule(await fetchRules(utils, project), rule.id);
      if (!isSameRule(current, edited.rule)) {
        setEdited({ ...edited, rule: current });
        throw new Error(
          'The rule has changed since you opened it. Save again to put yours in its place, or discard your changes and open the new one'
        );
      }
    }
    await fetch(URLS.notification(project), { method: rule.id ? 'put' : 'post', data: rule });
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
        onSave={saveRule}
        onClose={() => setEdited(null)}
      />
    );
  }

  const addRule = () =>
    open((current) => {
      const source = findTokenSource(current);
      return { rule: createRule(source), tokenSource: source?.ruleName || '' };
    });

  const editRule = (id: number | undefined) =>
    open((current) => ({ rule: findRule(current, id), tokenSource: '' }));

  const addCopy = (id: number | undefined) =>
    open((current) => {
      const source = findRule(current, id);
      return { rule: copyRule(source), tokenSource: source.ruleName };
    });

  return (
    <div className={styles.settings}>
      <label className={styles.switch} htmlFor="telegram-switch">
        <input
          id="telegram-switch"
          type="checkbox"
          checked={isTelegramOn}
          disabled={busy || !canEdit}
          onChange={({ target }) =>
            target.checked && !areAllOn ? setAsked(true) : switchTelegram(target.checked)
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
            disabled={busy || !canEdit}
            onChange={({ target }) =>
              run(() => switchRule(utils, project, rule.id, target.checked).then(setRules))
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
