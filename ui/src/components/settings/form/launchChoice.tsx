import common from '../../common/common.scss';
import { Launch } from '../../rules/types';
import shared from '../shared.scss';
import { useLaunches } from './useLaunches';

const getAttribute = ({ attributes = [] }: Launch, key: string) =>
  attributes
    .filter((attribute) => attribute.key === key)
    .map(({ value }) => value)
    .join(', ');

/** The keys of the attributes that are not the same in all launches. */
const findDifferences = (launches: Launch[]) => {
  const keys = launches.flatMap(({ attributes = [] }) => attributes.map(({ key }) => key || ''));
  return Array.from(new Set(keys)).filter(
    (key) => key && new Set(launches.map((launch) => getAttribute(launch, key))).size > 1
  );
};

const describeLaunch = (launch: Launch, differences: string[]) => {
  const details = differences.map((key) => getAttribute(launch, key)).filter(Boolean);
  const status = launch.status ? ` · ${launch.status.toLowerCase()}` : '';
  return `${launch.name} #${launch.number}${status}${
    details.length ? ` (${details.join(', ')})` : ''
  }`;
};

interface LaunchChoiceProps {
  state: ReturnType<typeof useLaunches>;
  /** The launch names of the rule. The user looks at one of them at a time. */
  launchNames: string[];
  onChoose: (launchId: string) => void;
}

/** The fields to choose a launch for the preview. */
export const LaunchChoice = ({ state, launchNames, onChoose }: LaunchChoiceProps) => {
  const { launches, launchId, launchName, hasOlder, busy, error, areOthers } = state;
  const differences = findDifferences(launches || []);
  return (
    <>
      {launchNames.length > 1 && (
        <label className={common.field} htmlFor="telegram-launch-name">
          <span className={common.label}>Launches to choose from</span>
          <select
            id="telegram-launch-name"
            className={common.input}
            value={launchName}
            onChange={({ target }) => state.chooseName(target.value)}
          >
            {launchNames.map((name) => (
              <option key={name} value={name}>
                {name}
              </option>
            ))}
          </select>
        </label>
      )}
      <div className={common.field}>
        <label htmlFor="telegram-launch">
          <span className={common.label}>Preview for the launch</span>
          <select
            id="telegram-launch"
            className={common.input}
            value={launchId}
            onChange={({ target }) => onChoose(target.value)}
          >
            {!launches?.length && (
              <option value="">{launches ? 'No finished launches' : 'Loading...'}</option>
            )}
            {launches?.map((launch) => (
              <option key={launch.id} value={launch.id}>
                {describeLaunch(launch, differences)}
              </option>
            ))}
          </select>
        </label>
        {areOthers && (
          <p className={common.note}>No finished launch fits the rule, so others are offered.</p>
        )}
        {hasOlder && (
          <button type="button" className={shared.link} disabled={busy} onClick={state.loadOlder}>
            Show older launches
          </button>
        )}
      </div>
      {error && <p className={common.problem}>{error}</p>}
    </>
  );
};
