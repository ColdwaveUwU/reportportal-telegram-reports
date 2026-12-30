import { act, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';

import { getButton, getField, openRule, openSettings, openTab } from './renderSettings';
import { createReportPortal, makeLaunch, makeRule } from './reportPortal';

describe('the launches of the preview', () => {
  const DEV = [{ key: 'env', value: 'dev' }];
  const getLaunches = () =>
    Array.from(screen.getByLabelText<HTMLSelectElement>('Preview for the launch').options).map(
      ({ value }) => value
    );

  it('are of any name of the rule and have its attributes', async () => {
    const portal = createReportPortal({
      rules: [makeRule({ launchNames: ['Desktop Tests', 'Web'], attributes: DEV })],
      launches: [
        makeLaunch(1),
        makeLaunch(2, { attributes: DEV }),
        makeLaunch(3, { name: 'Web', attributes: DEV }),
        makeLaunch(4, { name: 'Web' }),
      ],
    });
    await openRule(portal);
    expect(getLaunches()).toEqual(['2']);
    await userEvent.selectOptions(getField('Launches to choose from'), 'Web');
    await waitFor(() => expect(getLaunches()).toEqual(['3']));
  });

  it('are of the name chosen last, even when an earlier answer comes after it', async () => {
    const portal = createReportPortal({
      rules: [makeRule({ launchNames: ['Desktop Tests', 'Web', 'Mobile'] })],
      launches: [makeLaunch(1), makeLaunch(2, { name: 'Web' }), makeLaunch(3, { name: 'Mobile' })],
    });
    await openRule(portal);
    portal.control.holds = ({ url }) => url.includes('/launch?');
    await userEvent.selectOptions(getField('Launches to choose from'), 'Web');
    await userEvent.selectOptions(getField('Launches to choose from'), 'Mobile');
    await waitFor(() => expect(portal.held).toHaveLength(2));
    const [first, last] = portal.held;
    last.release();
    await waitFor(() => expect(getLaunches()).toEqual(['3']));
    await act(async () => first.release());
    expect(getLaunches()).toEqual(['3']);
  });

  it('are chosen anew by an attribute that cannot be searched by', async () => {
    const portal = createReportPortal({
      rules: [makeRule({ attributes: DEV })],
      launches: [
        makeLaunch(1, { attributes: DEV }),
        makeLaunch(2, { attributes: [...DEV, { key: 'os', value: 'mac, linux' }] }),
      ],
    });
    await openRule(portal);
    expect(getField('Preview for the launch').value).toBe('1');
    await userEvent.type(getField('Launch attributes: key'), 'os{Enter}');
    await userEvent.type(getField('Value'), 'mac, linux{Enter}');
    await waitFor(() => expect(getField('Preview for the launch').value).toBe('2'));
  });

  it('are found without the attributes when ReportPortal fails to search by them', async () => {
    const portal = createReportPortal({
      rules: [makeRule({ attributes: DEV })],
      launches: [makeLaunch(1), makeLaunch(2, { attributes: DEV })],
    });
    portal.control.fails = ({ url }) => (url.includes('compositeAttribute') ? 'Timeout' : '');
    await openRule(portal);
    expect(getLaunches()).toEqual(['1', '2']);
    expect(getField('Preview for the launch').value).toBe('2');
    expect(screen.getByText(/^The launches of the rule are not found.*: Timeout$/)).toBeTruthy();
  });

  it('are not said to be absent when they could not be searched for', async () => {
    const portal = createReportPortal({
      rules: [makeRule({ attributes: DEV })],
      launches: [makeLaunch(1), makeLaunch(2, { attributes: DEV })],
      pageSize: 1,
    });
    portal.control.fails = ({ url }) => (url.includes('compositeAttribute') ? 'Timeout' : '');
    await openRule(portal);
    expect(getLaunches()).toEqual(['1']);
    expect(screen.queryByText(/^No finished launch fits the rule/)).toBeNull();
  });

  it('are loaded page by page', async () => {
    const portal = createReportPortal({
      launches: [1, 2, 3].map((id) => makeLaunch(id)),
      pageSize: 2,
    });
    await openRule(portal);
    expect(getLaunches()).toEqual(['1', '2']);
    await userEvent.click(getButton('Show older launches'));
    await waitFor(() => expect(getLaunches()).toEqual(['1', '2', '3']));
    expect(screen.queryByRole('button', { name: 'Show older launches' })).toBeNull();
  });

  it('are others, with a word about it, when none fits the rule', async () => {
    const portal = createReportPortal({ rules: [makeRule({ attributes: DEV })] });
    await openRule(portal);
    expect(getLaunches()).toEqual(['35']);
    expect(screen.getByText(/^No finished launch fits the rule/)).toBeTruthy();
  });

  it('do not get an older page of those that were shown before', async () => {
    const portal = createReportPortal({
      rules: [makeRule({ launchNames: ['Desktop Tests', 'Web'] })],
      launches: [1, 2, 3, 4, 5].map((id) =>
        makeLaunch(id, { name: id > 3 ? 'Web' : 'Desktop Tests' })
      ),
      pageSize: 1,
    });
    await openRule(portal);
    portal.control.holds = ({ url }) => url.includes('page.page=2');
    await userEvent.click(getButton('Show older launches'));
    await waitFor(() => expect(portal.held).toHaveLength(1));
    await userEvent.selectOptions(getField('Launches to choose from'), 'Web');
    await waitFor(() => expect(getLaunches()).toEqual(['4']));
    await act(async () => portal.release());
    expect(getLaunches()).toEqual(['4']);
    portal.control.holds = () => false;
    await userEvent.click(getButton('Show older launches'));
    await waitFor(() => expect(getLaunches()).toEqual(['4', '5']));
  });

  it('may be none, and a mistake in the settings is told without them', async () => {
    const portal = createReportPortal({ launches: [] });
    portal.state.preview = { problems: ['there is no time zone "MSK"'] };
    await openSettings(portal);
    await userEvent.click(getButton('Edit'));
    expect(await screen.findByText('Cannot be sent: there is no time zone "MSK"')).toBeTruthy();
  });

  it('may be none, and the values are known without them', async () => {
    const portal = createReportPortal({ launches: [] });
    await openSettings(portal);
    await userEvent.click(getButton('Edit'));
    await screen.findByRole('tablist');
    await openTab('Message');
    expect(await screen.findByRole('button', { name: 'name Desktop Tests' })).toBeTruthy();
    expect(getField('Preview for the launch').textContent).toBe('No finished launches');
    expect(screen.queryByText(/characters$/)).toBeNull();
  });

  it('keep the chosen one while it fits the rule', async () => {
    const portal = createReportPortal({
      launches: [1, 2, 3].map((id) => makeLaunch(id, { attributes: DEV })),
    });
    await openRule(portal);
    await userEvent.selectOptions(getField('Preview for the launch'), '2');
    await userEvent.type(getField('Value'), 'dev{Enter}');
    await waitFor(() =>
      expect(portal.requests.some(({ url }) => url.includes('compositeAttribute'))).toBe(true)
    );
    await screen.findByText(/launch 2$/);
    expect(getField('Preview for the launch').value).toBe('2');
  });

  it('are not searched for wider when others are needed already', async () => {
    const portal = createReportPortal({
      rules: [makeRule({ launchNames: ['Desktop Tests', 'Web'], attributes: DEV })],
      launches: [makeLaunch(1, { name: 'Web', attributes: DEV })],
    });
    await openRule(portal);
    await userEvent.selectOptions(getField('Launches to choose from'), 'Web');
    await waitFor(() => expect(getLaunches()).toEqual(['1']));
    portal.control.holds = ({ url }) => url.includes('/launch?');
    await userEvent.selectOptions(getField('Launches to choose from'), 'Desktop Tests');
    await userEvent.selectOptions(getField('Launches to choose from'), 'Web');
    await waitFor(() => expect(portal.held).toHaveLength(2));
    const before = portal.requests.length;
    portal.control.holds = () => false;
    await act(async () => portal.release());
    expect(portal.requests).toHaveLength(before);
  });

  it('are shown once when a new launch has moved them to the next page', async () => {
    const portal = createReportPortal({
      launches: [1, 2, 3].map((id) => makeLaunch(id)),
      pageSize: 2,
    });
    await openRule(portal);
    portal.state.launches = [makeLaunch(9), ...portal.state.launches];
    await userEvent.click(getButton('Show older launches'));
    await waitFor(() => expect(getLaunches()).toEqual(['1', '2', '3']));
  });

  it('have to be there for a reply', async () => {
    const rules = [makeRule({ details: { triage: true } })];
    await openSettings(createReportPortal({ rules, launches: [] }));
    await userEvent.click(getButton('Edit'));
    await screen.findByRole('tablist');
    await openTab('Message');
    await screen.findByRole('button', { name: 'name Desktop Tests' });
    await openTab('Triage and reply');
    expect(screen.queryByText('The reply after the triage')).toBeNull();
  });

  it('are of another name when the chosen one is taken from the rule', async () => {
    const portal = createReportPortal({
      rules: [makeRule({ launchNames: ['Desktop Tests', 'Web', 'Mobile'] })],
      launches: [makeLaunch(1), makeLaunch(2, { name: 'Web' })],
    });
    await openRule(portal);
    await openTab('Sending');
    await userEvent.selectOptions(getField('Launches to choose from'), 'Web');
    await waitFor(() => expect(getLaunches()).toEqual(['2']));
    await userEvent.click(getButton('Web ×'));
    await waitFor(() => expect(getLaunches()).toEqual(['1']));
    await userEvent.click(getButton('Mobile ×'));
    /** With one name there is nothing to choose. */
    expect(screen.queryByLabelText('Launches to choose from')).toBeNull();
  });

  it('keep the chosen one when none fits any more', async () => {
    await openRule(createReportPortal({ launches: [makeLaunch(1), makeLaunch(2)] }));
    await userEvent.selectOptions(getField('Preview for the launch'), '2');
    await userEvent.type(getField('Value'), 'nobody{Enter}');
    await screen.findByText(/^No finished launch fits the rule/);
    expect(getField('Preview for the launch').value).toBe('2');
  });

  it('are searched for anew when the attributes are matched in another way', async () => {
    const portal = createReportPortal({
      rules: [makeRule({ attributes: [{ value: 'dev' }, { value: 'prod' }] })],
      launches: [
        makeLaunch(1, { attributes: [{ value: 'dev' }, { value: 'prod' }] }),
        makeLaunch(2, { attributes: DEV }),
      ],
    });
    await openRule(portal);
    expect(getLaunches()).toEqual(['1']);
    await userEvent.selectOptions(getField('How attributes are matched'), 'OR');
    await waitFor(() => expect(getLaunches()).toEqual(['1', '2']));
  });

  it('are named with the attributes they differ in, and with no other', async () => {
    const attributes = (os: string) => [...DEV, { key: 'os', value: os }];
    await openRule(
      createReportPortal({
        launches: [
          makeLaunch(1, { attributes: attributes('mac') }),
          makeLaunch(2, { attributes: attributes('linux') }),
        ],
      })
    );
    expect(screen.getByRole('option', { name: 'Desktop Tests #1 (mac)' })).toBeTruthy();
    expect(screen.getByRole('option', { name: 'Desktop Tests #2 (linux)' })).toBeTruthy();
  });

  it('are asked for once at a time, and again after a failure', async () => {
    const portal = createReportPortal({
      launches: [1, 2].map((id) => makeLaunch(id)),
      pageSize: 1,
    });
    await openRule(portal);
    portal.control.holds = ({ url }) => url.includes('page.page=2');
    portal.control.fails = ({ url }) => (url.includes('page.page=2') ? 'No connection' : '');
    await userEvent.click(getButton('Show older launches'));
    expect(getButton('Show older launches').disabled).toBe(true);
    portal.release();
    await screen.findByText('No connection');
    portal.control.fails = () => '';
    portal.control.holds = () => false;
    await userEvent.click(getButton('Show older launches'));
    await waitFor(() => expect(getLaunches()).toEqual(['1', '2']));
    expect(screen.queryByText('No connection')).toBeNull();
  });

  it('leave no word of a failure when others are found after it', async () => {
    const portal = createReportPortal();
    portal.control.fails = ({ url }) => (url.includes('/launch?') ? 'No connection' : '');
    await openSettings(portal);
    await userEvent.click(getButton('Edit'));
    await screen.findByText('No connection');
    portal.control.fails = () => '';
    await userEvent.type(getField('Launches'), 'Desktop Tests{Enter}');
    await waitFor(() => expect(getLaunches()).toEqual(['35']));
    expect(screen.queryByText('No connection')).toBeNull();
  });
});
