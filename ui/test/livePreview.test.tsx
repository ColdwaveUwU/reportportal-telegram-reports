import { act, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';

import { getButton, getField, openRule } from './renderSettings';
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
});
