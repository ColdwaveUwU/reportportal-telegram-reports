import { isLaunchOfRule, isPassed } from '../../rules/launches';
import { hasPassedMessage } from '../../rules/ruleSettings';
import { Launch, Rule } from '../../rules/types';
import { Portal } from '../../types';
import { useLaunches } from './useLaunches';

/** The messages of a rule, each with its own tab in the form. */
export type MessageKind = 'message' | 'passed' | 'triage';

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
  const [kind, setKind] = useState<MessageKind>('message');
  /** The launch each tab had last. It comes back with the tab. */
  const lastLaunches = useRef<{ [Tab in MessageKind]?: string }>({});
  /** The launch that the user has chosen. Newly loaded launches do not take its place. */
  const chosenByHand = useRef('');
  const hasOwn = hasPassedMessage(rule.ruleDetails);
  const findLaunch = (id: string) => launches?.find((launch) => String(launch.id) === id);
  const isLaunchPassed = isPassed(findLaunch(launchId));

  const isAbout = (launch: Launch | undefined, tab: MessageKind) =>
    Boolean(launch) && (isPassed(launch) === (tab === 'passed') || (tab === 'message' && !hasOwn));

  /**
   * Leaves the launch as it is when the tab is about it too, or when there is no better one. A
   * launch that the rule does not fit is taken only when it fits none.
   */
  const chooseLaunchFor = (tab: MessageKind) => {
    const last = findLaunch(lastLaunches.current[tab] || '');
    if (last && isAbout(last, tab)) {
      chooseLaunch(String(last.id));
      return;
    }
    if (isAbout(findLaunch(launchId), tab)) {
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
      chooseLaunchFor(kind);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps -- only new launches may have a better one
  }, [launches]);

  /** The triage tab shows the message that the launch really has. */
  const isPassedShown = kind === 'triage' ? isLaunchPassed : kind === 'passed';
  return {
    kind,
    isLaunchPassed,
    /** Which of the two messages is shown. */
    isPassedShown,
    /** Whether the launch has another message than the shown one. */
    isForeign: Boolean(launchId) && hasOwn && isPassedShown !== isLaunchPassed,
    openTab: (tab: MessageKind) => {
      lastLaunches.current[kind] = launchId;
      setKind(tab);
      chooseLaunchFor(tab);
    },
    openLaunch: (id: string) => {
      chooseLaunch(id);
      chosenByHand.current = id;
      const isChosenPassed = isPassed(findLaunch(id));
      if (kind === 'passed' ? !isChosenPassed : kind === 'message' && hasOwn && isChosenPassed) {
        setKind(isChosenPassed ? 'passed' : 'message');
      }
    },
  };
};
