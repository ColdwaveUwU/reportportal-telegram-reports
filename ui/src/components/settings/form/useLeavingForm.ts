import { Portal } from '../../types';

/**
 * Asks before the user leaves the form with unsaved changes: by its button, by a link of ReportPortal
 * or by closing the page. For the last one the browser shows a question of its own.
 */
export const useLeavingForm = ({ React }: Portal['lib'], isDirty: boolean, onClose: () => void) => {
  const { useEffect, useRef, useState } = React;
  /** Where the user wants to go. It is null while there is no question on the screen. */
  const [asked, setAsked] = useState<{ go: () => void } | null>(null);
  const isLeaving = useRef(false);

  useEffect(() => {
    if (!isDirty) {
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
      setAsked({
        go: () => {
          isLeaving.current = true;
          link.click();
          isLeaving.current = false;
        },
      });
    };
    const onUnload = (event: BeforeUnloadEvent) => event.preventDefault();
    document.addEventListener('click', onClick, true);
    window.addEventListener('beforeunload', onUnload);
    return () => {
      document.removeEventListener('click', onClick, true);
      window.removeEventListener('beforeunload', onUnload);
    };
  }, [isDirty]);

  return {
    asked,
    back: () => (isDirty ? setAsked({ go: onClose }) : onClose()),
    stay: () => setAsked(null),
  };
};
