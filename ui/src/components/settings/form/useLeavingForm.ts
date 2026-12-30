import { Portal } from '../../types';

interface Question {
  go: () => void;
}

/** By this time the browser has opened the other page, or it will not open at all. */
const LEAVING_TIME = 1000;

/** The part of the Navigation API that the form needs. TypeScript does not know it yet. */
interface NavigateEvent extends Event {
  navigationType: 'push' | 'replace' | 'reload' | 'traverse';
  /** Whether only the part of the address after "#" changes. */
  hashChange: boolean;
  destination: { url: string; key: string; sameDocument: boolean };
}

interface Navigation extends EventTarget {
  traverseTo: (key: string) => void;
}

/**
 * Asks before the user leaves the form with unsaved changes: by its button, by a link of
 * ReportPortal, by the "Back" button of the browser or by closing the page. For the last one the
 * browser shows a question of its own.
 */
export const useLeavingForm = ({ React }: Portal['lib'], isDirty: boolean, onClose: () => void) => {
  const { useEffect, useRef, useState } = React;
  /** Where the user wants to go. It is null while there is no question on the screen. */
  const [asked, setAsked] = useState<Question | null>(null);
  const isLeaving = useRef(false);

  const leave = (go: () => void) => {
    isLeaving.current = true;
    setTimeout(() => {
      isLeaving.current = false;
    }, LEAVING_TIME);
    go();
  };

  useEffect(() => {
    if (!isDirty) {
      /** The rule has been saved while the question was on the screen: nothing can be lost now. */
      setAsked(null);
      return undefined;
    }
    /** ReportPortal opens its pages by links. They are caught before it gets the click. */
    const onClick = (event: MouseEvent) => {
      const link = (event.target as Element).closest?.<HTMLAnchorElement>('a[href]');
      const isNewPage =
        event.button || event.ctrlKey || event.metaKey || event.shiftKey || event.altKey;
      if (!link || link.target === '_blank' || isNewPage || isLeaving.current) {
        return;
      }
      event.preventDefault();
      event.stopPropagation();
      setAsked({ go: () => leave(() => link.click()) });
    };
    /**
     * A new browser tells about a step before it is taken, and the step can be cancelled. The browser
     * lets a page cancel only one step back until the user does something on the page again.
     */
    const { navigation } = window as { navigation?: Navigation };
    const onNavigate = (event: Event) => {
      const { navigationType, hashChange, destination } = event as NavigateEvent;
      const isStep = navigationType === 'traverse' ? destination.sameDocument : hashChange;
      if (!isStep || !event.cancelable || isLeaving.current) {
        return;
      }
      event.preventDefault();
      setAsked({
        go: () =>
          leave(() => {
            if (navigationType === 'traverse') {
              navigation?.traverseTo(destination.key);
            } else {
              window.location.href = destination.url;
            }
          }),
      });
    };
    /**
     * The step could not be cancelled, and the address has changed. It is put back before the second
     * event about the same step, "hashchange": ReportPortal reads the address then and finds the
     * form.
     */
    const formAddress = window.location.href;
    const onMove = (event: Event) => {
      if (isLeaving.current) {
        return;
      }
      event.stopImmediatePropagation();
      if (window.location.href !== formAddress) {
        window.history.pushState(window.history.state, '', formAddress);
        setAsked({ go: () => leave(() => window.history.back()) });
      }
    };
    const onUnload = (event: BeforeUnloadEvent) => {
      if (!isLeaving.current) {
        event.preventDefault();
      }
    };
    document.addEventListener('click', onClick, true);
    navigation?.addEventListener('navigate', onNavigate);
    window.addEventListener('popstate', onMove, true);
    window.addEventListener('hashchange', onMove, true);
    window.addEventListener('beforeunload', onUnload);
    return () => {
      document.removeEventListener('click', onClick, true);
      navigation?.removeEventListener('navigate', onNavigate);
      window.removeEventListener('popstate', onMove, true);
      window.removeEventListener('hashchange', onMove, true);
      window.removeEventListener('beforeunload', onUnload);
    };
  }, [isDirty]);

  return {
    asked,
    back: () => (isDirty ? setAsked({ go: onClose }) : onClose()),
    /** A newer question stays on the screen. */
    stay: (answered: Question) => setAsked((current) => (current === answered ? null : current)),
  };
};
