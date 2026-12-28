import { render } from '@testing-library/react';
import React, { useState } from 'react';
import { describe, expect, it } from 'vitest';

import { PluginAuthor } from '../src/components/pluginAuthor';
import metadata from '../src/metadata.json';
import { createReportPortal } from './reportPortal';

interface Plugin {
  type: number;
  name: string;
  enabled: boolean;
  uploadedBy?: string;
}

const EMAIL: Plugin = { type: 1, name: 'email', enabled: true };
const TELEGRAM: Plugin = { type: 7, name: 'telegram', enabled: true };

/** A page with the store of ReportPortal: "updatePluginSuccess" puts a plugin in place of the one with the same type. */
const Page = ({ loaded, sent }: { loaded: unknown; sent: unknown[] }) => {
  const [store, setStore] = useState({ loaded, state: loaded });
  const state = store.loaded === loaded ? store.state : loaded;
  const dispatch = (action: any) => {
    sent.push(action);
    const plugins = (state as any).plugins.plugins.map((plugin: Plugin) =>
      plugin.type === action.payload.type ? action.payload : plugin
    );
    setStore({ loaded, state: { plugins: { plugins } } });
  };
  const lib = {
    ...createReportPortal().props.lib,
    useSelector: <T,>(selector: (from: unknown) => T) => selector(state),
    useDispatch: () => dispatch,
  };
  return <PluginAuthor lib={lib} />;
};

describe('the author of the plugin', () => {
  const NAMED = {
    type: 'updatePluginSuccess',
    payload: { ...TELEGRAM, uploadedBy: 'ColdwaveUwU' },
  };

  it('is added once to every list of plugins that is loaded, and nothing is drawn', () => {
    const sent: unknown[] = [];
    const { container, rerender } = render(
      <Page loaded={{ plugins: { plugins: [EMAIL, TELEGRAM] } }} sent={sent} />
    );
    expect(sent).toEqual([NAMED]);
    rerender(<Page loaded={{ plugins: { plugins: [TELEGRAM] } }} sent={sent} />);
    expect(sent).toEqual([NAMED, NAMED]);
    expect(container.innerHTML).toBe('');
  });

  it.each([
    ['another store', {}],
    ['no list', { plugins: {} }],
    ['a list of another kind', { plugins: { plugins: { telegram: TELEGRAM } } }],
    ['no such plugin', { plugins: { plugins: [EMAIL] } }],
    [
      'an author given by ReportPortal',
      { plugins: { plugins: [{ ...TELEGRAM, uploadedBy: 'x' }] } },
    ],
  ])('changes nothing when there is %s', (what, loaded) => {
    const sent: unknown[] = [];
    render(<Page loaded={loaded} sent={sent} />);
    expect(sent).toEqual([]);
  });

  it('has its place in the sidebar of the administrator', () => {
    expect(metadata.extensions).toContainEqual(
      expect.objectContaining({
        type: 'uiExtension:adminSidebarComponent',
        moduleName: './pluginAuthor',
      })
    );
  });
});
