import { Portal } from '../types';

export const LIST_ID = 'telegram-rules';
export const ADD_ID = 'telegram-add';

/** The id of a button of a rule, or of the question about its deletion. */
export const getPartId = (
  part: 'edit' | 'copy' | 'delete' | 'question',
  ruleId: number | undefined
) => `telegram-${part}-${ruleId}`;

/**
 * Moves the keyboard focus after a button disappears. Without this, the browser forgets the
 * position, and Tab starts from the top of the page. Call the returned function with the id of the
 * element that gets the focus next. If that element is gone too, the list gets the focus.
 */
export const useNextFocus = ({ React }: Portal['lib'], busy: boolean) => {
  const next = React.useRef('');

  /**
   * Waits until the page is not busy and the list is visible. While a rule is open, the form
   * replaces the list. If the user has already moved the focus, it stays there.
   */
  React.useEffect(() => {
    const list = document.getElementById(LIST_ID);
    if (!next.current || !list || busy) {
      return;
    }
    if (document.activeElement === document.body) {
      (document.getElementById(next.current) || list).focus();
    }
    next.current = '';
  });

  return (id: string) => {
    next.current = id;
  };
};
