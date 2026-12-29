import { cleanup, fireEvent, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';

import {
  findField,
  getAutoReport,
  getButton,
  getField,
  openRule,
  openSettings,
  RULES,
  saveRule,
  setText,
} from './renderSettings';
import { createReportPortal, encrypt, makeRule } from './reportPortal';

describe('the saving of a rule', () => {
  it('closes the form of a saved rule when only the list fails after it', async () => {
    const portal = createReportPortal();
    await openSettings(portal);
    await userEvent.click(getButton('Add a rule'));
    await userEvent.type(getField('Name'), 'Fresh');
    await userEvent.type(getField('Chat'), '-1002');
    portal.control.fails = ({ method, url }) =>
      method === 'get' && url.endsWith(RULES) ? 'The server is busy' : '';
    await userEvent.click(getButton('Create'));
    expect(await screen.findByText(/The rule is saved, but .*The server is busy/)).toBeTruthy();
    expect(screen.queryByRole('button', { name: 'Create' })).toBeNull();
    expect(portal.getSent('post', RULES)).toHaveLength(1);
  });

  it('keeps the form with the reason when the rule is not saved', async () => {
    const portal = createReportPortal();
    await openSettings(portal);
    await userEvent.click(getButton('Edit'));
    await userEvent.type(getField('Name'), ' 2');
    portal.control.fails = ({ method, url }) =>
      method === 'put' && url.endsWith(RULES) ? 'Refused' : '';
    await userEvent.click(getButton('Save'));
    expect(await screen.findByText('Refused')).toBeTruthy();
    expect(getField('Name').value).toBe('Nightly 2');
  });
});

describe('a rule a colleague has changed', () => {
  const CHANGED = makeRule({ ruleName: 'Renamed', details: { messageTemplate: 'New text' } });

  it.each(['Edit', 'Copy'])('is opened by "%s" as it is now', async (action) => {
    const portal = createReportPortal();
    await openSettings(portal);
    portal.state.rules = [CHANGED];
    await userEvent.click(getButton(action));
    expect((await findField('Message template')).value).toBe('New text');
    expect(getField('Name').value).toBe(action === 'Edit' ? 'Renamed' : 'Renamed copy');
  });

  it('is replaced only when the user saves again', async () => {
    const portal = createReportPortal();
    await openRule(portal);
    await userEvent.type(getField('Name'), ' 2');
    portal.state.rules = [CHANGED];
    await userEvent.click(getButton('Save'));
    expect(await screen.findByText(/^The rule has changed since you opened it/)).toBeTruthy();
    expect(portal.getSent('put', RULES)).toEqual([]);
    expect(getField('Name').value).toBe('Nightly 2');

    expect(await saveRule(portal)).toMatchObject({
      ruleName: 'Nightly 2',
      ruleDetails: { messageTemplate: 'Hello' },
    });
  });

  it('is noticed when it is changed while the secrets are encrypted', async () => {
    const portal = createReportPortal();
    await openRule(portal);
    await userEvent.type(getField('Name'), ' 2');
    portal.control.holds = ({ url }) => url.endsWith('hideSecrets');
    await userEvent.click(getButton('Save'));
    await waitFor(() => expect(portal.held).toHaveLength(1));
    portal.state.rules = [CHANGED];
    portal.release();
    expect(await screen.findByText(/^The rule has changed since you opened it/)).toBeTruthy();
    expect(portal.getSent('put', RULES)).toEqual([]);
  });

  it('is not taken for changed when only its chat is encrypted anew', async () => {
    const saved = (mark: string) =>
      makeRule({ details: { apiKey: encrypt('1:token'), chatId: `enc:${mark}` } });
    const portal = createReportPortal({ rules: [saved('-1001')] });
    await openRule(portal);
    await userEvent.type(getField('Name'), ' 2');
    portal.state.rules = [saved('=-1001')];
    portal.state.chats = { 'enc:=-1001': '-1001' };
    expect(await saveRule(portal)).toMatchObject({ ruleName: 'Nightly 2' });
  });

  it('gives its new token to the one that replaces it, unless another is typed', async () => {
    const withToken = (token: string) =>
      makeRule({ details: { apiKey: encrypt(token), chatId: encrypt('-1001') } });
    const replace = async (portal: ReturnType<typeof createReportPortal>) => {
      const { state } = portal;
      state.rules = [withToken('2:new')];
      await userEvent.click(getButton('Save'));
      expect(await screen.findByText(/^The rule has changed since you opened it/)).toBeTruthy();
      return (await saveRule(portal)).ruleDetails.apiKey;
    };
    const portal = createReportPortal({ rules: [withToken('1:revoked')] });
    await openRule(portal);
    await userEvent.type(getField('Name'), ' 2');
    expect(await replace(portal)).toBe(encrypt('2:new'));

    cleanup();
    const another = createReportPortal({ rules: [withToken('1:revoked')] });
    await openRule(another);
    await userEvent.type(getField('Bot token'), '3:typed');
    expect(await replace(another)).toBe(encrypt('3:typed'));
  });

  it('stays switched off when it is replaced', async () => {
    const portal = createReportPortal();
    await openRule(portal);
    await userEvent.type(getField('Name'), ' 2');
    portal.state.rules = [makeRule({ enabled: false })];
    await userEvent.click(getButton('Save'));
    expect(await screen.findByText(/^The rule has changed since you opened it/)).toBeTruthy();
    expect(screen.getByText(/^The rule is off/)).toBeTruthy();
    expect(await saveRule(portal)).toMatchObject({ ruleName: 'Nightly 2', enabled: false });
  });

  it('is not taken for changed when the server only orders it otherwise', async () => {
    const lists = {
      launchNames: ['Web', 'Desktop Tests'],
      attributes: [{ value: 'nightly' }, { key: 'os', value: 'mac' }],
    };
    const portal = createReportPortal({ rules: [makeRule(lists)] });
    await openRule(portal);
    await userEvent.type(getField('Name'), ' 2');
    portal.state.rules = [
      makeRule({
        launchNames: ['Desktop Tests', 'Web'],
        attributes: [
          { key: 'os', value: 'mac' },
          { key: null, value: 'nightly' },
        ],
      }),
    ];
    expect(await saveRule(portal)).toMatchObject({ ruleName: 'Nightly 2', ...lists });
  });

  it('is named when it is deleted', async () => {
    const portal = createReportPortal();
    await openSettings(portal);
    portal.state.rules = [];
    await userEvent.click(getButton('Edit'));
    expect(await screen.findByText('The rule is no longer in the project')).toBeTruthy();
    expect(screen.queryByText('Nightly')).toBeNull();
  });
});

describe('a rule that does the same as another', () => {
  it('is not saved until something in it is changed', async () => {
    const portal = createReportPortal();
    await openSettings(portal);
    await userEvent.click(getButton('Copy'));
    await userEvent.click(await screen.findByRole('button', { name: 'Create' }));
    expect(await screen.findByText(/^The rule “Nightly” sends the same to this chat/)).toBeTruthy();
    expect(portal.getSent('post', RULES)).toEqual([]);
    await userEvent.type(getField('Chat'), '2');
    await userEvent.click(getButton('Create'));
    await waitFor(() => expect(portal.getSent('post', RULES)).toHaveLength(1));
  });

  it('is found among encrypted rules', async () => {
    const details = { apiKey: encrypt('1:token'), chatId: encrypt('-1001') };
    const portal = createReportPortal({ rules: [makeRule({ details })] });
    await openSettings(portal);
    await userEvent.click(getButton('Copy'));
    await userEvent.click(await screen.findByRole('button', { name: 'Create' }));
    expect(await screen.findByText(/^The rule “Nightly” sends the same to this chat/)).toBeTruthy();
  });

  it('is not made by an edit either', async () => {
    const portal = createReportPortal({
      rules: [makeRule(), makeRule({ id: 2, ruleName: 'Other', details: { chatId: '-100' } })],
    });
    await openRule(portal);
    fireEvent.change(getField('Chat'), { target: { value: '-100' } });
    await userEvent.click(getButton('Save'));
    expect(await screen.findByText(/^The rule “Other” sends the same to this chat/)).toBeTruthy();
    expect(portal.getSent('put', RULES)).toEqual([]);
  });

  it('can be edited when there were two of them before', async () => {
    const portal = createReportPortal({
      rules: [makeRule(), makeRule({ id: 2, ruleName: 'Same', details: { apiKey: '2:other' } })],
    });
    await openRule(portal);
    await userEvent.type(getField('Bot token'), '3:new');
    expect((await saveRule(portal)).ruleDetails.apiKey).toBe(encrypt('1:token3:new'));
  });
});

describe('a refusal', () => {
  it('is told before the rules are looked at again', async () => {
    const portal = createReportPortal();
    await openRule(portal);
    setText('Name', 'Other');
    portal.control.fails = ({ method, url }) =>
      method === 'put' && url.endsWith(RULES) ? 'Refused' : '';
    /** Holds only the load after the refusal. There is also one before saving. */
    portal.control.holds = ({ method }) =>
      method === 'get' && portal.getSent('put', RULES).length > 0;
    await userEvent.click(getButton('Save'));
    expect((await screen.findByRole('alert')).textContent).toBe('Refused');
    expect(portal.held).toHaveLength(1);
    await userEvent.type(getField('Name'), ' name');
    expect(getField('Name').value).toBe('Other name');
    portal.release();
  });

  describe('of the page itself needs no look at the rules', () => {
    const WEB = makeRule({ id: 2, ruleName: 'Web', details: { chatId: '-1002' } });

    /** Clicks a control and returns how many GET requests there were before the error appeared. */
    const countReadings = async (
      { requests }: ReturnType<typeof createReportPortal>,
      control: HTMLElement,
      refusal: RegExp
    ) => {
      const count = () => requests.filter(({ method }) => method === 'get').length;
      const before = count();
      await userEvent.click(control);
      expect((await screen.findByRole('alert')).textContent).toMatch(refusal);
      return count() - before;
    };

    it('when another rule does the same', async () => {
      const portal = createReportPortal({ rules: [makeRule(), WEB] });
      await openRule(portal);
      setText('Chat', '-1002');
      expect(await countReadings(portal, getButton('Save'), /sends the same to this chat/)).toBe(0);
    });

    it('when a colleague has changed the rule, but for the one that has found that', async () => {
      const portal = createReportPortal({ rules: [makeRule(), WEB] });
      await openRule(portal);
      portal.state.rules = [makeRule({ ruleName: 'Theirs' }), WEB];
      setText('Name', 'Mine');
      expect(await countReadings(portal, getButton('Save'), /^The rule has changed since/)).toBe(1);
    });

    it('when the condition is not understood, but for the one that has read it', async () => {
      const details = { automatic: undefined, condition: 'broken' };
      const portal = createReportPortal({ rules: [makeRule({ details })] });
      await openSettings(portal);
      expect(await countReadings(portal, getAutoReport(), /^Auto-report is not switched on/)).toBe(
        1
      );
    });
  });
});

describe('a copy', () => {
  it('has a name of its own from the start', async () => {
    const rules = [makeRule(), makeRule({ id: 3, ruleName: 'Nightly copy' })];
    await openSettings(createReportPortal({ rules }));
    await userEvent.click(screen.getAllByRole('button', { name: 'Copy' })[0]);
    expect((await findField('Name')).value).toBe('Nightly copy 2');
  });

  it('says which rule its token is from', async () => {
    await openSettings(createReportPortal());
    await userEvent.click(getButton('Copy'));
    expect(await screen.findByText('Taken from the rule “Nightly”')).toBeTruthy();
  });
});
