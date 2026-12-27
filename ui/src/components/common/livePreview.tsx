import styles from './common.scss';
import { MessagePreview } from './messagePreview';
import { ExtensionProps, Launch } from './types';
import { describeError } from './utils';

const LAUNCHES_QUERY =
  'page.page=1&page.size=30&page.sort=startTime%2Cnumber%2CDESC&filter.ne.status=IN_PROGRESS';

const describeLaunch = ({ name, number, attributes = [] }: Launch) => {
  const details = attributes
    .filter(({ key }) => key === 'platform' || key === 'branch' || key === 'provider')
    .map(({ value }) => value);
  return `${name} #${number}${details.length ? ` (${details.join(', ')})` : ''}`;
};

interface LivePreviewProps {
  lib: ExtensionProps['lib'];
  utils: ExtensionProps['utils'];
  project: string;
  template: string;
  /** The launches to choose from are those of this name; the latest ones of any name when it is empty. */
  launchName: string;
  /** The latest launch that fits is chosen first. */
  isFitting: (launch: Launch) => boolean;
  /** The saved rule the message can be sent by; empty for a rule that is still being created. */
  ruleId: string;
}

/** Shows the message of a template for a launch chosen from the latest ones. */
export const LivePreview = ({
  lib,
  utils,
  project,
  template,
  launchName,
  isFitting,
  ruleId,
}: LivePreviewProps) => {
  const { useEffect, useState } = lib.React;
  const { fetch, URLS } = utils;
  const [launches, setLaunches] = useState<Launch[] | null>(null);
  const [launchId, setLaunchId] = useState('');
  const [error, setError] = useState('');

  useEffect(() => {
    let outdated = false;
    const nameFilter = launchName && `&filter.eq.name=${encodeURIComponent(launchName)}`;
    const url = `${URLS.launches(project).split('?')[0]}?${LAUNCHES_QUERY}${nameFilter}`;
    fetch<{ content: Launch[] }>(url)
      .then(({ content }) => {
        if (!outdated) {
          setLaunches(content);
          setLaunchId(String((content.find(isFitting) || content[0])?.id || ''));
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
              {describeLaunch(launch)}
            </option>
          ))}
        </select>
      </label>
      {error && <p className={styles.problem}>{error}</p>}
      <MessagePreview
        lib={lib}
        utils={utils}
        project={project}
        template={template}
        launchId={launchId}
        ruleId={ruleId}
      />
    </>
  );
};
