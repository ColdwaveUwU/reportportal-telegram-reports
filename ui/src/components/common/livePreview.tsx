import styles from './common.scss';
import { MessagePreview } from './messagePreview';
import { ExtensionProps, Launch, Preview, RuleDetails } from './types';
import { describeError } from './utils';

const LAUNCHES_QUERY =
  'page.page=1&page.size=30&page.sort=startTime%2Cnumber%2CDESC&filter.ne.status=IN_PROGRESS';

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
  details: RuleDetails;
  /** The launches to choose from are those of this name; the latest ones of any name when it is empty or new. */
  launchName: string;
  /** The latest launch that fits is chosen first. */
  isFitting: (launch: Launch) => boolean;
  /** The saved rule the message can be sent by; empty for a rule that is still being created. */
  ruleId: string;
  onPreview: (preview: Preview | null, launchId: string, condition: string) => void;
}

/** Shows the message of a rule for a launch chosen from the latest ones. */
export const LivePreview = ({
  lib,
  utils,
  project,
  details,
  launchName,
  isFitting,
  ruleId,
  onPreview,
}: LivePreviewProps) => {
  const { useEffect, useState } = lib.React;
  const { fetch, URLS } = utils;
  const [launches, setLaunches] = useState<Launch[] | null>(null);
  const [launchId, setLaunchId] = useState('');
  const [error, setError] = useState('');
  const differences = findDifferences(launches || []);

  useEffect(() => {
    let outdated = false;
    const load = (name: string) => {
      const nameFilter = name && `&filter.eq.name=${encodeURIComponent(name)}`;
      const url = `${URLS.launches(project).split('?')[0]}?${LAUNCHES_QUERY}${nameFilter}`;
      return fetch<{ content: Launch[] }>(url).then(({ content }) => content);
    };
    load(launchName)
      .then((found) => (found.length || !launchName ? found : load('')))
      .then((found) => {
        if (!outdated) {
          setLaunches(found);
          setLaunchId(String((found.find(isFitting) || found[0])?.id || ''));
          setError('');
        }
      })
      .catch((reason) => !outdated && setError(describeError(reason)));
    return () => {
      outdated = true;
    };
  }, [project, launchName]);

  return (
    <>
      <label className={styles.field} htmlFor="telegram-launch">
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
      {error && <p className={styles.problem}>{error}</p>}
      <MessagePreview
        lib={lib}
        utils={utils}
        project={project}
        details={details}
        launchId={launchId}
        ruleId={ruleId}
        onPreview={onPreview}
      />
    </>
  );
};
