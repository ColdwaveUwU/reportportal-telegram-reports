import { createPortal } from 'react-dom';

import { fetchRules, sendReport } from '../common/api';
import common from '../common/common.scss';
import { useRights } from '../common/rights';
import { RulePreview } from '../common/rulePreview';
import { useLatestAnswer } from '../common/useLatestAnswer';
import { isLaunchOfRule } from '../rules/launches';
import { describeOptions } from '../rules/options';
import { hasPassedMessage } from '../rules/ruleSettings';
import { Launch, Rule } from '../rules/types';
import { ExtensionProps } from '../types';
import { describeError } from '../utils';
import styles from './launchReport.scss';

/**
 * The "Send to Telegram" button of a finished launch in the list of launches. Its window shows the
 * message of a rule with the current results and sends it. This is useful after a review, when the
 * results differ from the automatic message.
 */
export const LaunchReport = ({
  lib,
  selectors,
  utils,
  item,
}: ExtensionProps & { item: Launch }) => {
  const { useLayoutEffect, useRef, useState } = lib.React;
  const { useSelector } = lib;
  const project = useSelector(selectors.projectIdSelector);
  const portal = { lib, utils, project };
  const { canSend } = useRights({ lib, selectors });
  const dialog = useRef<HTMLDialogElement>(null);
  const [isOpen, setOpen] = useState(false);
  const [rules, setRules] = useState<Rule[] | null>(null);
  const [ruleId, setRuleId] = useState('');
  const [error, setError] = useState('');

  /**
   * showModal() keeps the focus inside the window and closes it by Escape. Then the browser returns
   * the focus to the button.
   */
  useLayoutEffect(() => {
    if (isOpen) {
      dialog.current?.showModal();
    }
  }, [isOpen]);

  /**
   * The rules are loaded each time the window opens, because they may have changed since the last
   * time.
   */
  useLatestAnswer(lib, {
    key: isOpen ? project : null,
    ask: () => {
      setRules(null);
      setRuleId('');
      setError('');
      return fetchRules(portal);
    },
    onAnswer: (found) => {
      const fitting = found.find((rule) => rule.enabled && isLaunchOfRule(rule, item));
      setRules(found);
      setRuleId(String(fitting?.id || ''));
    },
    onFailure: (reason) => setError(describeError(reason)),
  });

  const rule = rules?.find(({ id }) => String(id) === ruleId);

  /**
   * The text is sent as it is shown, even if the rule has changed since. If the rule has a message
   * of its own for passed launches, the server chooses, because it knows the status of the launch now.
   */
  const getSenders = ({ ruleDetails }: Rule) => {
    const { messageTemplate = '', triageReply = '' } = ruleDetails;
    const send = (report: Parameters<typeof sendReport>[3]) => () =>
      sendReport(portal, String(item.id), ruleId, report);
    return {
      message: {
        id: ruleId,
        send: send(hasPassedMessage(ruleDetails) ? {} : { template: messageTemplate }),
      },
      reply: { id: ruleId, send: send({ text: triageReply }) },
    };
  };

  /** The sender may not be the one who wrote the rule, so buttons and the like must be in sight. */
  const options = describeOptions(rule?.ruleDetails.telegramOptions);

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
          /**
           * React sends clicks inside the window to the parent component too, which is the row of
           * the launch. ReportPortal would treat them as clicks on the launch.
           */
          // eslint-disable-next-line jsx-a11y/click-events-have-key-events, jsx-a11y/no-noninteractive-element-interactions -- the handler only stops the clicks
          <dialog
            ref={dialog}
            aria-label="Send to Telegram"
            className={styles.overlay}
            onClick={(event) => event.stopPropagation()}
            onClose={() => setOpen(false)}
          >
            <div className={`${styles.window} ${common.appear}`}>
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
                <RulePreview
                  portal={portal}
                  details={rule.ruleDetails}
                  launchId={String(item.id)}
                  senders={getSenders(rule)}
                  question={ruleId}
                />
              )}
              {options && (
                <p className={`${common.note} ${styles.options}`}>Also sent: {options}</p>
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
