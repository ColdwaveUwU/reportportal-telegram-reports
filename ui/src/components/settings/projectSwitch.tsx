import { writeSwitches } from '../common/api';
import common from '../common/common.scss';
import { PLUGIN } from '../rules/plugin';
import { ExtensionProps, Portal } from '../types';
import styles from './settings.scss';
import shared from './shared.scss';
import { Run } from './useAction';

const ALL_NOTIFICATIONS = 'notifications.enabled';
const TELEGRAM_NOTIFICATIONS = `notifications.${PLUGIN}.enabled`;

/**
 * The state of the project switch. Telegram works only if all notifications of the project are on
 * too.
 */
export const useProjectSwitch = (
  portal: Portal,
  { selectors, actions }: Pick<ExtensionProps, 'selectors' | 'actions'>,
  run: Run
) => {
  const { lib } = portal;
  const { useState } = lib.React;
  const { useDispatch, useSelector } = lib;
  const dispatch = useDispatch();
  const switches = useSelector(selectors.projectAttributesSelector);
  /** Whether the warning about all notifications is shown. */
  const [isAsked, setAsked] = useState(false);
  const areAllOn = String(switches[ALL_NOTIFICATIONS]) === 'true';

  const write = (isOn: boolean) => {
    setAsked(false);
    run(async () => {
      const changes = await writeSwitches(portal, {
        [TELEGRAM_NOTIFICATIONS]: String(isOn),
        ...(isOn && !areAllOn && { [ALL_NOTIFICATIONS]: 'true' }),
      });
      dispatch(actions.updateConfigurationAttributesAction(changes));
    });
  };

  return {
    /**
     * If nobody has used the switch yet, the project has no such attribute. The server treats that
     * as on.
     */
    isOn: areAllOn && String(switches[TELEGRAM_NOTIFICATIONS] ?? 'true') === 'true',
    isAsked,
    change: (isOn: boolean) => (isOn && !areAllOn ? setAsked(true) : write(isOn)),
    switchAllOn: () => write(true),
    leaveOff: () => setAsked(false),
  };
};

interface ProjectSwitchProps {
  state: ReturnType<typeof useProjectSwitch>;
  canEdit: boolean;
  busy: boolean;
}

export const ProjectSwitch = ({
  state: { isOn, isAsked, change, switchAllOn, leaveOff },
  canEdit,
  busy,
}: ProjectSwitchProps) => (
  <>
    <label className={shared.switch} htmlFor="telegram-switch">
      <input
        id="telegram-switch"
        type="checkbox"
        checked={isOn}
        disabled={!canEdit}
        aria-disabled={busy}
        onChange={({ target: { checked } }) => !busy && change(checked)}
      />
      <span className={common.label}>Send messages about launches to Telegram</span>
    </label>
    {isAsked && (
      <div role="alert" className={styles.warning}>
        All the notifications of this project are switched off. Telegram works only together with
        them, so the others that have rules, such as e-mail, will be sent again too.
        <div className={`${common.note} ${common.buttons}`}>
          <button
            type="button"
            className={`${common.button} ${shared.primary}`}
            disabled={busy}
            onClick={switchAllOn}
          >
            Switch all on
          </button>
          <button type="button" className={common.button} onClick={leaveOff}>
            Leave off
          </button>
        </div>
      </div>
    )}
  </>
);
