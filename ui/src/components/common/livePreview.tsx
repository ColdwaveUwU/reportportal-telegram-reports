import type { ReactNode } from 'react';

import { getAttributesFilter, isLaunchOfRule } from '../settings/rules';
import styles from './common.scss';
import { MessagePreview } from './messagePreview';
import { ExtensionProps, Launch, LaunchPage, Preview, Rule, RuleDetails } from './types';
import { describeError } from './utils';

const LAUNCHES_QUERY =
  'page.size=30&page.sort=startTime%2Cnumber%2CDESC&filter.ne.status=IN_PROGRESS';

const getAttribute = ({ attributes = [] }: Launch, key: string) =>
  attributes
    .filter((attribute) => attribute.key === key)
    .map(({ value }) => value)
    .join(', ');

/** The keys of the attributes the launches differ in. */
const findDifferences = (launches: Launch[]) => {
  const keys = launches.flatMap(({ attributes = [] }) => attributes.map(({ key }) => key || ''));
  return Array.from(new Set(keys)).filter(
    (key) => key && new Set(launches.map((launch) => getAttribute(launch, key))).size > 1
  );
};

const describeLaunch = (launch: Launch, differences: string[]) => {
  const details = differences.map((key) => getAttribute(launch, key)).filter(Boolean);
  return `${launch.name} #${launch.number}${details.length ? ` (${details.join(', ')})` : ''}`;
};

interface LivePreviewProps {
  lib: ExtensionProps['lib'];
  utils: ExtensionProps['utils'];
  project: string;
  /** The rule as it is in the form: its launches are offered, the latest that fits is chosen first. */
  rule: Rule;
  /** The saved rule the message can be sent by; empty for a rule that is still being created. */
  ruleId: string;
  onPreview: (preview: Preview | null, launchId: string, details: RuleDetails) => void;
  /** What stands under the message, for the launch that is chosen now: its message may be still on the way. */
  children: (launchId: string) => ReactNode;
}

/** Shows the message of a rule for a launch chosen from the finished ones. */
export const LivePreview = ({
  lib,
  utils,
  project,
  rule,
  ruleId,
  onPreview,
  children,
}: LivePreviewProps) => {
  const { useEffect, useState } = lib.React;
  const { fetch, URLS } = utils;
  const [launches, setLaunches] = useState<Launch[] | null>(null);
  const [launchId, setLaunchId] = useState('');
  const [chosenName, setChosenName] = useState('');
  /** What the shown launches were asked by, and how many pages of them are here. */
  const [loaded, setLoaded] = useState({ filter: '', page: 0, totalPages: 0 });
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const { launchNames } = rule;
  const launchName = launchNames.includes(chosenName) ? chosenName : launchNames[0] || '';
  const nameFilter = launchName && `&filter.eq.name=${encodeURIComponent(launchName)}`;
  const attributesFilter = getAttributesFilter(rule);
  /** Not the filter: that leaves out an attribute it cannot search by, and another launch may fit with it. */
  const attributes = JSON.stringify([rule.attributes, rule.attributesOperator]);
  const differences = findDifferences(launches || []);
  const isFitting = (launch: Launch) => isLaunchOfRule(rule, launch);

  const load = (filter: string, page: number) =>
    fetch<LaunchPage>(
      `${URLS.launches(project).split('?')[0]}?page.page=${page}&${LAUNCHES_QUERY}${filter}`
    );

  useEffect(() => {
    let outdated = false;
    /** The narrowest filter that finds something is used, so that there is a launch to look at in any case. */
    const loadFirst = async ([filter, ...wider]: string[], failure = ''): Promise<void> => {
      const found = await load(filter, 1).catch((reason) => {
        if (wider.length) {
          return describeError(reason);
        }
        throw reason;
      });
      if (outdated) {
        return;
      }
      if (typeof found === 'string' || (!found.content.length && wider.length)) {
        await loadFirst(wider, typeof found === 'string' ? found : failure);
        return;
      }
      const { content, page } = found;
      setLaunches(content);
      setLoaded({ filter, page: 1, totalPages: page.totalPages });
      setLaunchId((current) => {
        const kept = content.find(({ id }) => String(id) === current);
        const chosen = kept && isFitting(kept) ? kept : content.find(isFitting) || kept;
        return String((chosen || content[0])?.id || '');
      });
      setError(
        failure && `The launches of the rule are not found, so others are offered: ${failure}`
      );
    };
    loadFirst(Array.from(new Set([nameFilter + attributesFilter, nameFilter, '']))).catch(
      (reason) => !outdated && setError(describeError(reason))
    );
    return () => {
      outdated = true;
    };
  }, [project, nameFilter, attributes]);

  /** Adds the next page of the same launches; it is of no use when others have been asked for meanwhile. */
  const loadOlder = () => {
    setBusy(true);
    load(loaded.filter, loaded.page + 1)
      .then(({ content, page: { totalPages } }) => {
        const known = new Set(launches?.map(({ id }) => id));
        const added = content.filter(({ id }) => !known.has(id));
        setLaunches((current) =>
          current === launches ? [...(launches || []), ...added] : current
        );
        setLoaded((current) =>
          current === loaded ? { ...loaded, page: loaded.page + 1, totalPages } : current
        );
        setError('');
      })
      .catch((reason) => setError(describeError(reason)))
      .finally(() => setBusy(false));
  };

  return (
    <>
      {launchNames.length > 1 && (
        <label className={styles.field} htmlFor="telegram-launch-name">
          <span className={styles.label}>Launches to choose from</span>
          <select
            id="telegram-launch-name"
            className={styles.input}
            value={launchName}
            onChange={({ target }) => setChosenName(target.value)}
          >
            {launchNames.map((name) => (
              <option key={name} value={name}>
                {name}
              </option>
            ))}
          </select>
        </label>
      )}
      <div className={styles.field}>
        <label htmlFor="telegram-launch">
          <span className={styles.label}>Preview for the launch</span>
          <select
            id="telegram-launch"
            className={styles.input}
            value={launchId}
            onChange={({ target }) => setLaunchId(target.value)}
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
        {launches && launches.length > 0 && !error && !launches.some(isFitting) && (
          <p className={styles.note}>No finished launch fits the rule, so others are offered.</p>
        )}
        {loaded.page < loaded.totalPages && (
          <button type="button" className={styles.link} disabled={busy} onClick={loadOlder}>
            Show older launches
          </button>
        )}
      </div>
      {error && <p className={styles.problem}>{error}</p>}
      <MessagePreview
        lib={lib}
        utils={utils}
        project={project}
        details={rule.ruleDetails}
        launchId={launchId}
        ruleId={ruleId}
        isReply={false}
        onPreview={onPreview}
      />
      {children(launchId)}
    </>
  );
};
