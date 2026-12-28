import { createPortal } from 'react-dom';

import { fetchRules } from '../common/api';
import common from '../common/common.scss';
import { MessagePreview } from '../common/messagePreview';
import { ExtensionProps, Launch, Rule } from '../common/types';
import { describeError } from '../common/utils';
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
  const { useEffect, useState } = lib.React;
  const project = lib.useSelector(selectors.projectIdSelector);
  const [isOpen, setOpen] = useState(false);
  const [rules, setRules] = useState<Rule[] | null>(null);
  const [ruleId, setRuleId] = useState('');
  const [error, setError] = useState('');

  useEffect(() => {
    if (!isOpen) {
      return;
    }
    setRules(null);
    setError('');
    fetchRules(utils, project)
      .then((found) => {
        const fitting = found.find(
          ({ launchNames = [] }) => !launchNames.length || launchNames.includes(item.name)
        );
        setRules(found);
        setRuleId(String((fitting || found[0])?.id || ''));
      })
      .catch((reason) => setError(describeError(reason)));
  }, [isOpen, project]);

  const rule = rules?.find(({ id }) => String(id) === ruleId);

  return (
    <>
      <button type="button" className={styles.open} onClick={() => setOpen(true)}>
        Send to Telegram
      </button>
      {isOpen &&
        createPortal(
          // eslint-disable-next-line jsx-a11y/click-events-have-key-events, jsx-a11y/no-static-element-interactions
          <div className={styles.overlay} onClick={(event) => event.stopPropagation()}>
            <div role="dialog" aria-label="Send to Telegram" className={styles.window}>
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
                  {!rules?.length && (
                    <option value="">
                      {rules ? 'No Telegram rules in this project' : 'Loading...'}
                    </option>
                  )}
                  {rules?.map(({ id, ruleName }) => (
                    <option key={id} value={id}>
                      {ruleName}
                    </option>
                  ))}
                </select>
              </label>
              {error && <p className={common.problem}>{error}</p>}
              {rule && (
                <MessagePreview
                  lib={lib}
                  utils={utils}
                  project={project}
                  details={rule.ruleDetails}
                  launchId={String(item.id)}
                  ruleId={ruleId}
                  onPreview={null}
                />
              )}
              <div className={styles.close}>
                <button type="button" className={common.button} onClick={() => setOpen(false)}>
                  Close
                </button>
              </div>
            </div>
          </div>,
          document.body
        )}
    </>
  );
};
