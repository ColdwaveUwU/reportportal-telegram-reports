import common from '../common/common.scss';
import { useRights } from '../common/rights';
import { ExtensionProps, Portal } from '../types';
import { AssistantHelp } from './assistantHelp';
import { RuleEditor } from './form/ruleEditor';
import { ProjectSwitch, useProjectSwitch } from './projectSwitch';
import { RuleRow } from './ruleRow';
import styles from './settings.scss';
import shared from './shared.scss';
import { useAction } from './useAction';
import { useConditionProblems } from './useConditionProblems';
import { useDeletion } from './useDeletion';
import { ADD_ID, LIST_ID, useNextFocus } from './useNextFocus';
import { useOpenedRule } from './useOpenedRule';
import { useRules } from './useRules';
import { useSendCases } from './useSendCases';

interface ProjectSettingsProps extends Pick<ExtensionProps, 'selectors' | 'actions'> {
  portal: Portal;
}

/**
 * The tab with the list of rules, or with the form of one rule. All hooks are called here, so the
 * errors and the open questions are kept while the form is shown.
 */
const ProjectSettings = ({ portal, selectors, actions }: ProjectSettingsProps) => {
  const { lib } = portal;
  const { useSelector } = lib;
  const { canEdit, canSend } = useRights({ lib, selectors });
  const defectTypes = useSelector(selectors.defectTypesSelector);
  const describeCase = useSendCases(lib);
  const { busy, error, run } = useAction(lib);
  const focusNext = useNextFocus(lib, busy);
  const projectSwitch = useProjectSwitch(portal, { selectors, actions }, run);
  const list = useRules(portal, { canEdit, run, onGone: () => focusNext(LIST_ID) });
  const { rules, isFailed, start, switchRule, switchReport } = list;
  const describeProblem = useConditionProblems(portal, rules);
  const { askedId, ask, keep, remove } = useDeletion(portal, list, run, focusNext);
  const form = useOpenedRule(portal, list, run, focusNext);
  const { opened, add, edit, copy } = form;

  if (opened) {
    return (
      <RuleEditor
        portal={portal}
        saved={opened.rule}
        tokenSource={opened.tokenSource}
        isCreated={opened.isCreated}
        project={{
          ruleNames: form.otherNames,
          launchNames: form.launchNames,
          defectTypes,
          isTelegramOn: projectSwitch.isOn,
        }}
        onSave={form.save}
        onClose={() => form.close()}
      />
    );
  }

  const tryAgain = () => {
    focusNext(LIST_ID);
    start();
  };

  return (
    <div className={`${shared.page} ${styles.settings}`}>
      <ProjectSwitch state={projectSwitch} canEdit={canEdit} busy={busy} />
      <p className={common.note}>
        A rule with Auto-report is sent when a launch is finished and its auto-analysis is over.
        {canSend &&
          ` Any rule can also be sent by hand${
            canEdit ? ': from its form here or' : ''
          } from the list of launches.`}
        {!canEdit && ' Only project managers and administrators can change the rules.'}
      </p>
      {error && (
        <p role="alert" className={common.problem}>
          {error}
        </p>
      )}
      {!rules && isFailed && (
        <button
          type="button"
          className={common.button}
          aria-disabled={busy}
          onClick={() => !busy && tryAgain()}
        >
          Try again
        </button>
      )}
      <div id={LIST_ID} role="group" aria-label="Rules" tabIndex={-1} className={styles.list}>
        {rules?.length === 0 && (
          <p>There are no rules yet: add one to choose a chat and a message.</p>
        )}
        {rules?.map((rule) => (
          <RuleRow
            key={rule.id}
            rule={rule}
            canEdit={canEdit}
            busy={busy}
            isAsked={askedId === rule.id}
            conditionProblem={describeProblem(rule)}
            describeCase={describeCase}
            actions={{ switchRule, switchReport, edit, copy, askToDelete: ask, keep, remove }}
          />
        ))}
      </div>
      {rules && canEdit && (
        <button
          id={ADD_ID}
          type="button"
          className={`${common.button} ${shared.primary} ${styles.add}`}
          disabled={busy}
          onClick={add}
        >
          Add a rule
        </button>
      )}
      {rules && canEdit && (
        <div className={styles.help}>
          <AssistantHelp portal={portal} />
        </div>
      )}
    </div>
  );
};

/**
 * The Telegram tab in the project settings. The Notifications page of ReportPortal can edit the
 * same rules. But it does not set the bot token and does not check conditions.
 */
export const Settings = ({ lib, selectors, actions, utils }: ExtensionProps) => {
  const { useSelector } = lib;
  const project = useSelector(selectors.projectIdSelector);
  /**
   * The key resets the whole tab for another project. A late answer for the previous project is
   * lost with it.
   */
  return (
    <ProjectSettings
      key={project}
      portal={{ lib, utils, project }}
      selectors={selectors}
      actions={actions}
    />
  );
};
