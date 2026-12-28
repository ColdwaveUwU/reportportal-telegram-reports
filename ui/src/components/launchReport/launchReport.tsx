import { createPortal } from 'react-dom';

import { fetchRules } from '../common/api';
import common from '../common/common.scss';
import { MessagePreview } from '../common/messagePreview';
import { useRights } from '../common/rights';
import { ExtensionProps, Launch, Rule } from '../common/types';
import { describeError } from '../common/utils';
import { hasTriage, isLaunchOfRule } from '../settings/rules';
import styles from './launchReport.scss';

/**
 * The button of a finished launch in the list: shows the message of a rule with the results the launch has now, and
 * sends it - after a review, for one, when the marks have changed since the automatic message.
 */
export const LaunchReport = ({
  lib,
  selectors,
  utils,
  item,
}: ExtensionProps & { item: Launch }) => {
  const { useEffect, useLayoutEffect, useRef, useState } = lib.React;
  const project = lib.useSelector(selectors.projectIdSelector);
  const { canSend } = useRights({ lib, selectors });
  const dialog = useRef<HTMLDialogElement>(null);
  const [isOpen, setOpen] = useState(false);
  const [rules, setRules] = useState<Rule[] | null>(null);
  const [ruleId, setRuleId] = useState('');
  const [error, setError] = useState('');

  /** The browser keeps the focus in such a window, closes it by Escape and gives the focus back to the button. */
  useLayoutEffect(() => {
    if (isOpen) {
      dialog.current?.showModal();
    }
  }, [isOpen]);

  useEffect(() => {
    if (!isOpen) {
      return undefined;
    }
    let outdated = false;
    setRules(null);
    setRuleId('');
    setError('');
    fetchRules(utils, project)
      .then((found) => {
        if (!outdated) {
          const fitting = found.find((rule) => rule.enabled && isLaunchOfRule(rule, item));
          setRules(found);
          setRuleId(String(fitting?.id || ''));
        }
      })
      .catch((reason) => !outdated && setError(describeError(reason)));
    return () => {
      outdated = true;
    };
  }, [isOpen, project]);

  const rule = rules?.find(({ id }) => String(id) === ruleId);

  const describeChoice = () => {
    if (error) {
      return 'The rules are not loaded';
    }
    if (!rules) {
      return 'Loading...';
    }
    return rules.length ? 'Choose a rule' : 'No Telegram rules in this project';
  };

  if (!canSend) {
    return null;
  }
  return (
    <>
      <button type="button" className={styles.open} onClick={() => setOpen(true)}>
        Send to Telegram
      </button>
      {isOpen &&
        createPortal(
          // eslint-disable-next-line jsx-a11y/click-events-have-key-events, jsx-a11y/no-noninteractive-element-interactions
          <dialog
            ref={dialog}
            aria-label="Send to Telegram"
            className={styles.overlay}
            onClick={(event) => event.stopPropagation()}
            onClose={() => setOpen(false)}
          >
            <div className={styles.window}>
              <h2 className={styles.title}>
                {item.name} #{item.number}
              </h2>
              <label className={common.field} htmlFor="telegram-report-rule">
                <span className={common.label}>Notification rule</span>
                <select
                  id="telegram-report-rule"
                  className={common.input}
                  value={ruleId}
                  onChange={({ target }) => setRuleId(target.value)}
                >
                  {!ruleId && <option value="">{describeChoice()}</option>}
                  {rules?.map(({ id, ruleName }) => (
                    <option key={id} value={id}>
                      {ruleName}
                    </option>
                  ))}
                </select>
              </label>
              {rules && rules.length > 0 && !ruleId && (
                <p className={common.note}>No enabled rule fits this launch.</p>
              )}
              {error && <p className={common.problem}>{error}</p>}
              {rule && (
                <MessagePreview
                  lib={lib}
                  utils={utils}
                  project={project}
                  details={rule.ruleDetails}
                  launchId={String(item.id)}
                  ruleId={ruleId}
                  isReply={false}
                  onPreview={null}
                />
              )}
              {rule && hasTriage(rule.ruleDetails) && (
                <div className={common.answer}>
                  <span className={common.label}>The reply after the triage</span>
                  <MessagePreview
                    lib={lib}
                    utils={utils}
                    project={project}
                    details={rule.ruleDetails}
                    launchId={String(item.id)}
                    ruleId={ruleId}
                    isReply
                    onPreview={null}
                  />
                </div>
              )}
              <div className={styles.close}>
                <button
                  type="button"
                  className={common.button}
                  onClick={() => dialog.current?.close()}
                >
                  Close
                </button>
              </div>
            </div>
          </dialog>,
          document.body
        )}
    </>
  );
};
