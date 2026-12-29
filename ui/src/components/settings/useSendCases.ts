import { SEND_CASES } from '../rules/sendCase';
import { Portal } from '../types';

/**
 * Returns the label of a ReportPortal choice in the language of the user. An unknown choice is
 * shown as it is.
 */
export const useSendCases = ({ useIntl }: Portal['lib']) => {
  const { formatMessage } = useIntl();
  return (sendCase: string) =>
    SEND_CASES[sendCase]
      ? formatMessage({
          id: `AddEditNotificationCaseModal.dropdownValue${sendCase[0].toUpperCase()}${sendCase.slice(
            1
          )}`,
          defaultMessage: SEND_CASES[sendCase],
        })
      : sendCase;
};
