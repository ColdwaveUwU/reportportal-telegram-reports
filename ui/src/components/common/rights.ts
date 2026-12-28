import { ExtensionProps } from './types';

/** The project roles of ReportPortal that may change the settings of a project. */
const EDITORS = ['PROJECT_MANAGER'];
/** Those the server sends a report for. */
const SENDERS = ['MEMBER', ...EDITORS];

/** What the user may do with Telegram in the project. The server checks it too: this only hides what it would refuse. */
export const useRights = ({ lib, selectors }: Pick<ExtensionProps, 'lib' | 'selectors'>) => {
  const role = lib.useSelector(selectors.activeProjectRoleSelector);
  const isAdmin = lib.useSelector(selectors.isAdminSelector);
  return {
    canEdit: isAdmin || EDITORS.includes(role),
    canSend: isAdmin || SENDERS.includes(role),
  };
};
