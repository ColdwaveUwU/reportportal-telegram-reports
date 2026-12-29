import { fetchLaunches } from '../../common/api';
import { useLatestAnswer } from '../../common/useLatestAnswer';
import { getAttributesFilter, isLaunchOfRule } from '../../rules/launches';
import { Launch, Rule } from '../../rules/types';
import { LaunchPage, Portal } from '../../types';
import { describeError } from '../../utils';

/** The first page of launches, the filter that found it, and the error of a narrower filter. */
interface Found extends LaunchPage {
  filter: string;
  failure: string;
}

interface Loaded {
  launches: Launch[] | null;
  filter: string;
  page: number;
  totalPages: number;
}

/**
 * Tries the filters from narrow to wide until one finds a launch. The user should always have a
 * launch to look at.
 */
const findFirst = async (
  portal: Portal,
  [filter, ...wider]: string[],
  isOutdated: () => boolean,
  failed = ''
): Promise<Found> => {
  let failure = failed;
  const page = await fetchLaunches(portal, filter, 1).catch((reason) => {
    if (!wider.length) {
      throw reason;
    }
    failure = describeError(reason);
    return null;
  });
  if (page && (page.content.length || !wider.length)) {
    return { ...page, filter, failure };
  }
  if (isOutdated()) {
    throw new Error('Nobody waits for the launches any more');
  }
  return findFirst(portal, wider, isOutdated, failure);
};

/** Loads finished launches for the preview. If the rule matches none, other launches are shown. */
export const useLaunches = (portal: Portal, rule: Rule) => {
  const { useState } = portal.lib.React;
  const [launchId, chooseLaunch] = useState('');
  const [chosenName, chooseName] = useState('');
  /** The loaded launches, their filter and the number of loaded pages. */
  const [loaded, setLoaded] = useState<Loaded>({
    launches: null,
    filter: '',
    page: 0,
    totalPages: 0,
  });
  const { launches } = loaded;
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  const { launchNames, attributes, attributesOperator } = rule;
  const launchName = launchNames.includes(chosenName) ? chosenName : launchNames[0] || '';
  const nameFilter = launchName && `&filter.eq.name=${encodeURIComponent(launchName)}`;
  const isFitting = (launch: Launch) => isLaunchOfRule(rule, launch);

  /**
   * Keeps the chosen launch if it matches the rule. Otherwise chooses the newest one that matches.
   */
  const chooseAmong = (content: Launch[]) =>
    chooseLaunch((current) => {
      const kept = content.find(({ id }) => String(id) === current);
      const chosen = kept && isFitting(kept) ? kept : content.find(isFitting) || kept;
      return String((chosen || content[0])?.id || '');
    });

  useLatestAnswer(portal.lib, {
    /**
     * The filter cannot replace the attributes in this key. It skips attributes with a comma, but
     * such an attribute can still change which launch matches.
     */
    key: JSON.stringify([portal.project, nameFilter, attributes, attributesOperator]),
    ask: (isOutdated) => {
      const filters = new Set([nameFilter + getAttributesFilter(rule), nameFilter, '']);
      return findFirst(portal, Array.from(filters), isOutdated);
    },
    onAnswer: ({ content, page: { totalPages }, filter, failure }) => {
      setLoaded({ launches: content, filter, page: 1, totalPages });
      chooseAmong(content);
      setError(
        failure && `The launches of the rule are not found, so others are offered: ${failure}`
      );
    },
    onFailure: (reason) => setError(describeError(reason)),
  });

  /** Loads the next page. The answer is ignored if the list has changed meanwhile. */
  const loadOlder = () => {
    setBusy(true);
    fetchLaunches(portal, loaded.filter, loaded.page + 1)
      .then(({ content, page: { totalPages } }) => {
        const known = new Set(launches?.map(({ id }) => id));
        const added = content.filter(({ id }) => !known.has(id));
        const all = [...(launches || []), ...added];
        setLoaded((current) =>
          current === loaded
            ? { ...loaded, launches: all, page: loaded.page + 1, totalPages }
            : current
        );
        setError('');
      })
      .catch((reason) => setError(describeError(reason)))
      .finally(() => setBusy(false));
  };

  return {
    launches,
    launchId,
    chooseLaunch,
    launchName,
    chooseName,
    hasOlder: loaded.page < loaded.totalPages,
    loadOlder,
    busy,
    error,
    /** Whether the shown launches do not match the rule. */
    areOthers: Boolean(launches?.length) && !error && !launches?.some(isFitting),
  };
};
