import { ExtensionProps } from '../types';

/** The project roles that may edit the settings of a project. */
const EDITORS = ['PROJECT_MANAGER'];
/** The project roles that may send a message. */
const SENDERS = ['MEMBER', ...EDITORS];

/**
 * What the user may do with Telegram in this project. The server checks the rights again. The page
 * only hides what the server would refuse.
 */
export const useRights = ({ lib, selectors }: Pick<ExtensionProps, 'lib' | 'selectors'>) => {
  const { useSelector } = lib;
  const role = useSelector(selectors.activeProjectRoleSelector);
  const isAdmin = useSelector(selectors.isAdminSelector);
  return {
    canEdit: isAdmin || EDITORS.includes(role),
    canSend: isAdmin || SENDERS.includes(role),
  };
};
