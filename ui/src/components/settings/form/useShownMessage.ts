import { isLaunchOfRule, isPassed } from '../../rules/launches';
import { hasPassedMessage } from '../../rules/ruleSettings';
import { Launch, Rule } from '../../rules/types';
import { Portal } from '../../types';
import { FormTab } from './useFormTabs';
import { useLaunches } from './useLaunches';

/** The tabs about one message. The other tabs may have any launch in the preview. */
const MESSAGE_TABS: FormTab[] = ['message', 'passed', 'triage'];

/**
 * Keeps the open tab and the launch of the preview together, so the preview shows the message that
 * the user edits. A tab chooses a launch it is about, and a launch opens the tab of its message.
 */
export const useShownMessage = (
  { React }: Portal['lib'],
  rule: Rule,
  { launches, launchId, chooseLaunch }: ReturnType<typeof useLaunches>
) => {
  const { useEffect, useRef, useState } = React;
  const [openedTab, setOpenedTab] = useState<FormTab>('main');
  /**
   * The launch each tab had last. It comes back with the tab. The tabs that are not about a message
   * have one launch for all of them.
   */
  const lastLaunches = useRef<{ [place: string]: string }>({});
  const getPlace = (tab: FormTab) => (MESSAGE_TABS.includes(tab) ? tab : 'settings');
  /**
   * The launch that the user has chosen. It stays on every tab it is right for, and newly loaded
   * launches do not take its place.
   */
  const chosenByHand = useRef('');
  const hasOwn = hasPassedMessage(rule.ruleDetails);
  const findLaunch = (id: string) => launches?.find((launch) => String(launch.id) === id);
  const isLaunchPassed = isPassed(findLaunch(launchId));

  const isAbout = (launch: Launch | undefined, tab: FormTab) =>
    Boolean(launch) &&
    (!MESSAGE_TABS.includes(tab) ||
      isPassed(launch) === (tab === 'passed') ||
      (tab === 'message' && !hasOwn));

  /**
   * Leaves the launch as it is when the tab is about it too, or when there is no better one. A
   * launch that the rule does not fit is taken only when it fits none.
   */
  const chooseLaunchFor = (tab: FormTab) => {
    const known = [chosenByHand.current, lastLaunches.current[getPlace(tab)], launchId]
      .map((id) => findLaunch(id || ''))
      .find((launch) => isAbout(launch, tab));
    if (known) {
      chooseLaunch(String(known.id));
      return;
    }
    const fitting = launches?.filter((launch) => isLaunchOfRule(rule, launch)) || [];
    const found = (fitting.length ? fitting : launches || []).find((launch) =>
      isAbout(launch, tab)
    );
    if (found) {
      chooseLaunch(String(found.id));
    }
  };

  useEffect(() => {
    if (!chosenByHand.current || chosenByHand.current !== launchId) {
      lastLaunches.current = {};
      chooseLaunchFor(openedTab);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps -- only new launches may have a better one
  }, [launches]);

  /** The other tabs show the message that the launch really has. */
  const isPassedShown = openedTab === 'passed' || (openedTab !== 'message' && isLaunchPassed);
  return {
    openedTab,
    isLaunchPassed,
    /** Which of the two messages is shown. */
    isPassedShown,
    /** Whether the launch has another message than the shown one. */
    isForeign: Boolean(launchId) && hasOwn && isPassedShown !== isLaunchPassed,
    openTab: (tab: FormTab) => {
      lastLaunches.current[getPlace(openedTab)] = launchId;
      setOpenedTab(tab);
      chooseLaunchFor(tab);
    },
    openLaunch: (id: string) => {
      chooseLaunch(id);
      chosenByHand.current = id;
      const chosen = findLaunch(id);
      /** With no launch right for the tab, the user can only choose among the others. */
      const hasRight = launches?.some((launch) => isAbout(launch, openedTab));
      if (openedTab !== 'triage' && hasRight && !isAbout(chosen, openedTab)) {
        setOpenedTab(isPassed(chosen) ? 'passed' : 'message');
      }
    },
  };
};
