import { findLabel } from '../rules/sendCase';
import { Portal } from '../types';

/**
 * Returns the label of a ReportPortal choice in the language of the user. An unknown choice is
 * shown as it is.
 */
export const useSendCases = ({ useIntl }: Portal['lib']) => {
  const { formatMessage } = useIntl();
  return (sendCase: string) => {
    const label = findLabel(sendCase);
    return label
      ? formatMessage({
          id: `AddEditNotificationCaseModal.dropdownValue${sendCase[0].toUpperCase()}${sendCase.slice(
            1
          )}`,
          defaultMessage: label,
        })
      : sendCase;
  };
};
