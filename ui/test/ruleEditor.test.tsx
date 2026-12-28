import { act, fireEvent, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';

import { getButton, getField, openRule, openSettings, saveRule } from './renderSettings';
import { createReportPortal, makeRule, SERVER_TEMPLATE } from './reportPortal';

const RULES = 'settings/notification';
const SEND = 'Send to the chat of the rule';

const setText = (label: string, value: string) =>
  fireEvent.change(getField(label), { target: { value } });

const getOptions = (label: string) =>
  Array.from(getField(label).list?.querySelectorAll('option') || [], ({ value }) => value);

describe('launch attributes', () => {
  const ODD = [{ value: 'https://ci/42' }, { key: 'a:b', value: 'c' }];

  it('stay as they are when another is added or removed (2)', async () => {
    const portal = createReportPortal({
      rules: [makeRule({ attributes: [...ODD, { key: 'x', value: 'y' }] })],
    });
    await openRule(portal);
    await userEvent.click(getButton('x: y ×'));
    await userEvent.type(getField('Launch attributes: key'), 'platform{Enter}');
    expect(document.activeElement).toBe(getField('Value'));
    await userEvent.type(getField('Value'), 'http://linux:1{Enter}');
    expect((await saveRule(portal)).attributes).toEqual([
      ...ODD,
      { key: 'platform', value: 'http://linux:1' },
    ]);
  });

  it('may have no key, and a key alone is not lost in silence', async () => {
    const portal = createReportPortal();
    await openRule(portal);
    await userEvent.type(getField('Value'), 'nightly{Enter}');
    await userEvent.type(getField('Launch attributes: key'), 'platform');
    await userEvent.click(getButton('Save'));
    expect(screen.getByText('Type a value for the key, or clear the key')).toBeTruthy();
    expect(portal.getSent('put', RULES)).toEqual([]);
    await userEvent.clear(getField('Launch attributes: key'));
    expect((await saveRule(portal)).attributes).toEqual([{ value: 'nightly' }]);
  });

  it('are offered by the search of ReportPortal', async () => {
    const portal = createReportPortal({
      attributeKeys: ['platform', 'branch'],
      attributeValues: ['linux', 'mac'],
    });
    await openRule(portal);
    await userEvent.type(getField('Launch attributes: key'), 'plat');
    await waitFor(() => expect(getOptions('Launch attributes: key')).toEqual(['platform']));
    setText('Launch attributes: key', 'platform');
    await userEvent.type(getField('Value'), 'l');
    await waitFor(() => expect(getOptions('Value')).toEqual(['linux', 'mac']));
    expect(portal.requests.pop()?.url).toContain('filter.eq.attributeKey=platform');
    await userEvent.type(getField('Compare with the previous launch of the same'), 'bra');
    await waitFor(() =>
      expect(getOptions('Compare with the previous launch of the same')).toContain('branch?')
    );
  });
});

describe('the values of an attribute', () => {
  it('are not offered for another key', async () => {
    const portal = createReportPortal({ attributeValues: ['linux', 'mac'] });
    await openRule(portal);
    setText('Launch attributes: key', 'platform');
    await userEvent.type(getField('Value'), 'li');
    await waitFor(() => expect(getOptions('Value')).toEqual(['linux', 'mac']));
    await userEvent.type(getField('Value'), 'nux{Enter}');
    expect(document.activeElement).toBe(getField('Value'));
    setText('Launch attributes: key', 'branch');
    expect(getOptions('Value')).toEqual([]);
  });
});

describe('a text left in a field', () => {
  it('is saved by one click, and nothing moves before the click is over (17)', async () => {
    const portal = createReportPortal();
    await openRule(portal);
    await userEvent.type(getField('Launches'), 'Web');
    const user = userEvent.setup();
    await user.pointer({ keys: '[MouseLeft>]', target: getButton('Save') });
    expect(screen.queryByRole('button', { name: 'Web ×' })).toBeNull();
    await user.pointer({ keys: '[/MouseLeft]', target: getButton('Save') });
    await waitFor(() =>
      expect(portal.getSent('put', RULES)).toMatchObject([{ launchNames: ['Web'] }])
    );
  });
});

describe('the message', () => {
  it('is sent only as it is shown (4)', async () => {
    const portal = createReportPortal();
    await openRule(portal);
    await screen.findByText('Hello / launch 35');
    portal.control.holds = ({ url }) => url.endsWith('previewMessage');
    setText('Message template', 'Changed');
    expect(getButton(SEND).disabled).toBe(true);
    await waitFor(() => expect(portal.held).toHaveLength(1));
    expect(screen.getByText('Hello / launch 35')).toBeTruthy();
    expect(getButton(SEND).disabled).toBe(true);
    portal.release();
    await screen.findByText('Changed / launch 35');
    await userEvent.click(getButton(SEND));
    expect(portal.getSent('put', 'sendReport')).toMatchObject([{ template: 'Changed' }]);
  });

  it('is not sent with settings that are not saved yet', async () => {
    await openRule(createReportPortal());
    expect(getButton(SEND)).toBeTruthy();
    setText('Chat', '-1002');
    expect(screen.queryByRole('button', { name: SEND })).toBeNull();
    setText('Chat', '-1001');
    expect(getButton(SEND)).toBeTruthy();
    fireEvent.change(screen.getByLabelText(/^Time zone of dates/), { target: { value: '+03:00' } });
    expect(screen.queryByRole('button', { name: SEND })).toBeNull();
  });

  it('is the one for the last text, even when an earlier answer comes after it', async () => {
    const portal = createReportPortal();
    await openRule(portal);
    portal.control.holds = ({ url }) => url.endsWith('previewMessage');
    setText('Message template', 'One');
    await waitFor(() => expect(portal.held).toHaveLength(1));
    setText('Message template', 'Two');
    await waitFor(() => expect(portal.held).toHaveLength(2));
    const [first, last] = portal.held;
    last.release();
    await screen.findByText('Two / launch 35');
    await act(async () => first.release());
    expect(screen.getByText('Two / launch 35')).toBeTruthy();
  });

  it('gets a value at its end until the user has chosen a place (5)', async () => {
    await openRule(createReportPortal());
    const template = getField('Message template');
    template.setSelectionRange(0, 0);
    await userEvent.click(getButton('name Desktop Tests'));
    expect(template.value).toBe('Hello{name}');
  });

  it('gets a value where the user has put the cursor (5)', async () => {
    await openRule(createReportPortal());
    const template = getField('Message template');
    await userEvent.click(template);
    template.setSelectionRange(0, 0);
    await userEvent.click(getButton('name Desktop Tests'));
    expect(template.value).toBe('{name}Hello');
  });

  it('has the attributes the rule compares by in a short ready text', async () => {
    const values = Object.fromEntries('abcde'.split('').map((key) => [`attributes.${key}`, '1']));
    const portal = createReportPortal({
      rules: [makeRule({ details: { comparedBy: ['e', 'b?', 'absent'] } })],
      values,
    });
    await openRule(portal);
    await userEvent.click(getButton('Короткое'));
    const [, compared] = getField('Message template').value.split('\n');
    expect(compared).toBe('[{attributes.e?}][ · {attributes.b?}]');
    await userEvent.click(getButton('e ×'));
    await userEvent.click(getButton('b? ×'));
    await userEvent.click(getButton('Short'));
    const [, few] = getField('Message template').value.split('\n');
    expect(few).toBe('[{attributes.a?}][ · {attributes.b?}][ · {attributes.c?}]');
  });

  it('is filled by every button with the text of its language', async () => {
    await openRule(createReportPortal());
    const template = getField('Message template');
    const fill = async (name: string) => {
      await userEvent.click(getButton(name));
      return template.value;
    };
    expect(await fill('Full')).toBe(SERVER_TEMPLATE);
    const short = await fill('Short');
    expect(short).toContain('\nPassed {statistics$executions$passed} of ');
    expect(short).toContain('\n{newFailures.list?}');
    expect(await fill('Полное')).toMatch(/^<b>ЗАПУСК ЗАВЕРШЁН:<\/b>\n/);
    const shortRussian = await fill('Короткое');
    expect(shortRussian).toContain('\nПрошло {statistics$executions$passed} из ');
    expect(shortRussian).toContain('\n{newFailures.list?}');
  });

  it('is not filled with the full text before the server has told it', async () => {
    const portal = createReportPortal();
    portal.control.holds = ({ url }) => url.endsWith('previewMessage');
    await openSettings(portal);
    await userEvent.click(getButton('Edit'));
    expect(getButton('Full').disabled).toBe(true);
    expect(getButton('Полное').disabled).toBe(false);
    await waitFor(() => expect(portal.held).not.toHaveLength(0));
    portal.release();
    await waitFor(() => expect(getButton('Full').disabled).toBe(false));
  });
});
