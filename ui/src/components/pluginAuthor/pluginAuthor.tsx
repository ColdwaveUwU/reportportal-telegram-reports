import { PLUGIN } from '../rules/plugin';
import { ExtensionProps } from '../types';

const AUTHOR = 'ColdwaveUwU';

/** A plugin in the ReportPortal store. Only the fields used here are listed. */
interface Plugin {
  name: string;
  uploadedBy?: string;
}

/**
 * Finds this plugin in the ReportPortal store. The structure of the store is not a public API, so
 * every step is checked.
 */
const findPlugin = (state: unknown) => {
  const { plugins } = (state as { plugins?: { plugins?: Plugin[] } }).plugins || {};
  return Array.isArray(plugins) ? plugins.find(({ name }) => name === PLUGIN) : undefined;
};

/**
 * Shows the author on the plugin card in Administrate - Plugins. ReportPortal takes the name from
 * "uploadedBy", but its server never sends that field, and the card says "by ReportPortal". This
 * component adds the field to the list in the browser. It draws nothing. It is in the admin sidebar
 * only because ReportPortal renders the sidebar on that page.
 */
export const PluginAuthor = ({ lib }: Pick<ExtensionProps, 'lib'>) => {
  const { useEffect } = lib.React;
  const { useDispatch, useSelector } = lib;
  const plugin = useSelector(findPlugin);
  const dispatch = useDispatch();

  useEffect(() => {
    if (plugin && !plugin.uploadedBy) {
      dispatch({ type: 'updatePluginSuccess', payload: { ...plugin, uploadedBy: AUTHOR } });
    }
  }, [plugin, dispatch]);

  return null;
};
