import type { FocusEvent, RefObject } from 'react';

import { Portal } from '../../types';
import { isFieldLeft } from '../../utils';

/**
 * Closes the list when the user leaves the field. Pass the returned function to "onBlur". The list
 * takes space, so closing it moves everything below. If a mouse press closed it at once, the
 * pressed button would move away before the click. So after a mouse press the list closes when the
 * button is released. The "blur" event does not say what caused it, so the hook tracks the mouse
 * itself.
 */
export const useLeaving = (
  { React }: Portal['lib'],
  field: RefObject<HTMLElement>,
  close: () => void
) => {
  const isPressed = React.useRef(false);

  React.useEffect(() => {
    const press = () => {
      isPressed.current = true;
    };
    const release = () => {
      isPressed.current = false;
      setTimeout(() => document.activeElement !== field.current && close());
    };
    document.addEventListener('mousedown', press, true);
    document.addEventListener('mouseup', release, true);
    return () => {
      document.removeEventListener('mousedown', press, true);
      document.removeEventListener('mouseup', release, true);
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps -- "close" only sets a state, so an old one works too
  }, []);

  return (event: FocusEvent) => {
    if (isFieldLeft(event) && !isPressed.current) {
      close();
    }
  };
};
