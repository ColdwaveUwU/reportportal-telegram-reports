import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';

import contract from '../../src/test/resources/contract.json';
import {
  checkCondition,
  COMMANDS,
  fetchPreview,
  hideSecrets,
  sendReport,
  showChats,
} from '../src/components/common/api';
import { isLaunchOfRule } from '../src/components/rules/launches';
import { PLUGIN } from '../src/components/rules/plugin';
import { isEncrypted, RULE_SETTINGS } from '../src/components/rules/ruleSettings';
import { getField, openSettings } from './renderSettings';
import { createReportPortal, encrypt, makeLaunch, makeRule } from './reportPortal';

const sorted = (names: string[]) => [...names].sort();

/** The tests of the server read the same file, so neither side can rename something alone. */
describe('the contract with the server', () => {
  const server = () => {
    const { props, state, requests } = createReportPortal();
    return { utils: props.utils, project: state.project, requests };
  };

  it('has the name of the plugin and the settings of a rule', () => {
    expect(PLUGIN).toBe(contract.plugin);
    expect(sorted(Object.keys(RULE_SETTINGS))).toEqual(sorted(contract.ruleSettings));
  });

  /** The server may have more commands. Some are only for scripts. */
  it('has every command the page runs', async () => {
    expect(contract.commands).toEqual(expect.arrayContaining([...COMMANDS]));
    const { requests, ...at } = server();
    const secret = makeRule({ details: { chatId: encrypt('-1001') } });
    await checkCondition(at, '1 > 0');
    await hideSecrets(at, secret);
    await showChats(at, [secret]);
    await sendReport(at, '35', '1', { template: '' });
    await sendReport(at, '35', '1', { text: '' });
    const commands = requests.map(({ url }) => url.split('/').pop() as string);
    expect(sorted(commands)).toEqual(sorted([...COMMANDS]));
  });

  it('has the fields of a preview', async () => {
    const preview = await fetchPreview(server(), '35', {}, false);
    expect(sorted(Object.keys(preview))).toEqual(sorted(contract.previewAnswer));
    const defaults = Object.entries(RULE_SETTINGS).filter(([, { hasDefault }]) => hasDefault);
    expect(sorted(defaults.map(([name]) => name))).toEqual(sorted(contract.previewSettings));
    expect(sorted(Object.keys(preview.settings))).toEqual(sorted(contract.previewSettings));
  });

  it('has the switch of the project', async () => {
    const reportPortal = createReportPortal();
    await openSettings(reportPortal);
    await userEvent.click(getField('Send messages about launches to Telegram'));
    await screen.findByText('Nightly');
    expect(reportPortal.getSent('put', 'project')).toEqual([
      { configuration: { attributes: { [contract.projectSwitch]: 'false' } } },
    ]);
  });

  it('has the mark of an encrypted value', () => {
    expect(isEncrypted(`${contract.encryptedMark}abc`)).toBe(true);
    expect(isEncrypted(contract.encryptedMark.slice(0, -1))).toBe(false);
    expect(isEncrypted(`a ${contract.encryptedMark}abc`)).toBe(false);
  });

  it.each(contract.launchOfRule)(
    'tells the launches of a rule: $name',
    ({ rule, launch, fits }) => {
      expect(isLaunchOfRule(makeRule(rule), makeLaunch(1, launch))).toBe(fits);
    }
  );
});
