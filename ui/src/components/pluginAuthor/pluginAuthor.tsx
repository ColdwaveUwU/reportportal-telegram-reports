import { ExtensionProps } from '../common/types';

const PLUGIN = 'telegram';
const AUTHOR = 'ColdwaveUwU';

/** What ReportPortal keeps of a plugin in its store; the rest of it is passed on as it is. */
interface Plugin {
  name: string;
  uploadedBy?: string;
}

/** The store is not a part of what ReportPortal promises to plugins, so nothing is taken for granted. */
const findPlugin = (state: unknown) => {
  const { plugins } = (state as { plugins?: { plugins?: Plugin[] } }).plugins || {};
  return Array.isArray(plugins) ? plugins.find(({ name }) => name === PLUGIN) : undefined;
};

/**
 * Names the author on the card of the plugin in Administrate - Plugins. ReportPortal takes the name from "uploadedBy" and
 * writes "by ReportPortal" without it. Its server never sends that field, so it is added to the list the browser has. The
 * component draws nothing: it is in the sidebar of the administrator only to be on that page, and takes no place there.
 */
export const PluginAuthor = ({ lib }: Pick<ExtensionProps, 'lib'>) => {
  const plugin = lib.useSelector(findPlugin);
  const dispatch = lib.useDispatch();

  lib.React.useEffect(() => {
    if (plugin && !plugin.uploadedBy) {
      dispatch({ type: 'updatePluginSuccess', payload: { ...plugin, uploadedBy: AUTHOR } });
    }
  }, [plugin]);

  return null;
};
