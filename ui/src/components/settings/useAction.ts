import { Portal } from '../types';
import { describeError } from '../utils';

/** Runs a request. The page is busy until it ends, and a failure is shown as an error. */
export type Run = (action: () => Promise<unknown>) => void;

/**
 * Allows only one action at a time. While the page is busy, most buttons are disabled. The
 * checkboxes and "Try again" only look disabled (aria-disabled) and ignore presses. If they were
 * really disabled, the browser would take the focus away from them.
 */
export const useAction = ({ React }: Portal['lib']) => {
  const [busy, setBusy] = React.useState(false);
  const [error, setError] = React.useState('');

  const run: Run = (action) => {
    setBusy(true);
    setError('');
    action()
      .catch((reason) => setError(describeError(reason)))
      .finally(() => setBusy(false));
  };

  return { busy, error, run };
};
