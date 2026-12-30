import { act, cleanup, fireEvent, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';

import { SEARCH_DELAY } from '../src/components/settings/controls/hintedInput';
import { getSamples } from '../src/components/settings/form/samples';
import {
  findField,
  getButton,
  getField,
  isChanged,
  leaveWindow,
  openRule,
  openSettings,
  openTab,
  pressWhileComposing,
  RULES,
  saveRule,
  setText,
  waitOut,
} from './renderSettings';
import {
  createReportPortal,
  makeLaunch,
  makeRule,
  Request,
  SERVER_DEFAULTS,
  SERVER_TEMPLATE,
} from './reportPortal';

const SEND = 'Send to the chat of the rule';

const getOptions = (label: string) =>
  Array.from(getField(label).list?.querySelectorAll('option') || [], ({ value }) => value);

describe('the address of a rule', () => {
  const getLinks = () =>
    ['How to find the number', 'How to create a bot'].map(
      (name) => screen.queryByRole<HTMLAnchorElement>('link', { name })?.hash
    );

  it('keeps the links to where to get it while a new rule is filled in', async () => {
    await openSettings(createReportPortal({ rules: [] }));
    await userEvent.click(getButton('Add a rule'));
    await findField('Chat');
    expect(getLinks()).toEqual(['#chat-id', '#create-bot']);
    const help = document.getElementById(getField('Chat').getAttribute('aria-describedby') || '');
    expect(help?.textContent).toContain('Add the bot to this chat first');
    setText('Chat', '-1');
    setText('Bot token', '1:a');
    expect(getLinks()).toEqual(['#chat-id', '#create-bot']);
  });

  it('has no links where it is known already', async () => {
    const portal = createReportPortal();
    await openSettings(portal);
    await userEvent.click(getButton('Add a rule'));
    await findField('Chat');
    expect(getLinks()).toEqual(['#chat-id', undefined]);
    await userEvent.click(getButton('Back to the rules'));
    await userEvent.click(await screen.findByRole('button', { name: 'Edit' }));
    await findField('Chat');
    expect(getLinks()).toEqual([undefined, undefined]);
  });
});

describe('launch attributes', () => {
  const ODD = [{ value: 'https://ci/42' }, { key: 'a:b', value: 'c' }];

  it('stay as they are when another is added or removed', async () => {
    const portal = createReportPortal({
      rules: [makeRule({ attributes: [...ODD, { key: 'x', value: 'y' }] })],
    });
    await openRule(portal);
    await openTab('Sending');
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

describe('the search of values', () => {
  it('is not begun for a field that is left at once', async () => {
    const portal = createReportPortal();
    await openRule(portal);
    getField('Launch attributes: key').focus();
    setText('Launch attributes: key', 'os');
    getField('Name').focus();
    await waitOut(SEARCH_DELAY);
    expect(portal.requests.some(({ url }) => url.includes('attribute/keys'))).toBe(false);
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
  it('is saved by one click, and nothing moves before the click is over', async () => {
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

  it.each([
    ['Launches', 'Web', { launchNames: ['Web'] }],
    ['Value', 'dev', { attributes: [{ value: 'dev' }] }],
    ['Compare with the previous launch of the same', 'os', { ruleDetails: { comparedBy: ['os'] } }],
    ['Options of Telegram', 'a:1', { ruleDetails: { telegramOptions: { a: 1 } } }],
  ])('is a change of the rule: %s', async (label, text, saved) => {
    const portal = createReportPortal();
    await openRule(portal);
    setText(label, text);
    expect(isChanged()).toBe(true);
    /** fireEvent does not move the focus, so the field has not added its text yet. */
    fireEvent.click(getButton('Save'));
    await waitFor(() => expect(portal.getSent('put', RULES)).toMatchObject([saved]));
  });

  it('is added to what the server compares by when the rule says nothing of that', async () => {
    const portal = createReportPortal({
      rules: [makeRule({ details: { comparedBy: undefined } })],
    });
    await openRule(portal);
    setText('Compare with the previous launch of the same', 'os');
    fireEvent.click(getButton('Save'));
    await waitFor(() =>
      expect(portal.getSent('put', RULES)).toMatchObject([
        { ruleDetails: { comparedBy: [...SERVER_DEFAULTS.comparedBy, 'os'] } },
      ])
    );
  });

  it('is a change even when it is a key alone', async () => {
    await openRule(createReportPortal());
    setText('Launch attributes: key', 'os');
    expect(isChanged()).toBe(true);
  });

  it('is not added when the user only looks into another window', async () => {
    await openRule(createReportPortal());
    await userEvent.type(getField('Launches'), 'Desk');
    leaveWindow(getField('Launches'));
    expect(getField('Launches').value).toBe('Desk');
    await userEvent.type(getField('Value'), 'de');
    leaveWindow(getField('Value'));
    expect(getField('Value').value).toBe('de');
  });

  it('is not added by Enter while a word is being composed', async () => {
    await openRule(createReportPortal());
    await userEvent.type(getField('Launches'), 'にほ');
    pressWhileComposing(getField('Launches'), 'Enter');
    expect(getField('Launches').value).toBe('にほ');
  });
});

describe('the form while the rule is being saved', () => {
  it('takes nothing, keeps the focus and is open again when the rule is refused', async () => {
    const portal = createReportPortal();
    await openRule(portal);
    setText('Name', 'First');
    const isSaving = ({ method, url }: Request) => method === 'put' && url.endsWith(RULES);
    portal.control.holds = isSaving;
    portal.control.fails = (request) => (isSaving(request) ? 'Refused' : '');
    await userEvent.click(getButton('Save'));
    await waitFor(() => expect(portal.held).toHaveLength(1));
    await userEvent.type(getField('Name'), ' and more');
    expect(getField('Name').value).toBe('First');
    expect(document.activeElement).toBe(getButton('Save'));
    /** In a browser, a disabled button would lose the focus. */
    expect(getButton('Save').disabled).toBe(false);
    expect(getButton('Save').getAttribute('aria-disabled')).toBe('true');
    portal.control.holds = () => false;
    portal.release();
    expect((await screen.findByRole('alert')).textContent).toBe('Refused');
    await userEvent.type(getField('Name'), ' and more');
    expect(getField('Name').value).toBe('First and more');
  });

  it('saves it once by two quick presses', async () => {
    const portal = createReportPortal();
    await openRule(portal);
    setText('Name', 'Other');
    await userEvent.dblClick(getButton('Save'));
    await screen.findByText('Other');
    expect(portal.getSent('put', RULES)).toHaveLength(1);
  });

  it('creates it once, however long the server answers', async () => {
    const portal = createReportPortal({ rules: [] });
    await openSettings(portal);
    await userEvent.click(getButton('Add a rule'));
    await findField('Name');
    setText('Name', 'New');
    setText('Chat', '-1005');
    setText('Bot token', '1:new');
    portal.control.holds = ({ method }) => method === 'post';
    await userEvent.click(getButton('Create'));
    await waitFor(() => expect(portal.held).toHaveLength(1));
    await userEvent.click(getButton('Create'));
    expect(getButton('Back to the rules').disabled).toBe(true);
    portal.release();
    await screen.findByText('New');
    expect(portal.getSent('post', RULES)).toHaveLength(1);
  });
});

it('the form is a group of fields named by the rule', async () => {
  await openRule(createReportPortal());
  expect(screen.getByRole('group', { name: 'Nightly' }).contains(getField('Name'))).toBe(true);
});

describe('a mistake in the form', () => {
  /** The fields in the order of the form, each with its mistake and a correct value. */
  const FIELDS = [
    ['Name', 'Name the rule', 'Nightly'],
    ['Chat', 'This is not a chat: enter a number, such as -1001234567890, or @channel', '-1001'],
    ['Bot token', 'The bot token is needed to send', '1:token'],
    ['Condition', 'Not understood: broken is unknown', '1 > 0'],
    ['Value', 'Type a value for the key, or clear the key', 'linux'],
  ];

  it.each(FIELDS)(
    'leads to %s when that is the first, and is told with it',
    async (label, mistake) => {
      const details = { chatId: 'abc', apiKey: '', condition: 'broken' };
      await openRule(createReportPortal({ rules: [makeRule({ details })] }));
      setText('Name', ' ');
      setText('Launch attributes: key', 'os');
      const number = FIELDS.findIndex(([name]) => name === label);
      FIELDS.slice(0, number).forEach(([name, , right]) => setText(name, right));
      await waitFor(() => expect(getButton('Save').disabled).toBe(false));
      await userEvent.click(getButton('Save'));
      const field = getField(label);
      expect(document.activeElement).toBe(field);
      expect(field.getAttribute('aria-invalid')).toBe('true');
      const [described] = (field.getAttribute('aria-describedby') || '').split(' ');
      const text = document.getElementById(described);
      expect(text?.textContent).toBe(mistake);
      setText(label, FIELDS[number][2]);
      await waitFor(() => expect(field.getAttribute('aria-invalid')).toBe('false'));
      expect(field.hasAttribute('aria-describedby')).toBe(false);
    }
  );

  it('is not the own name of the rule in other letters', async () => {
    const portal = createReportPortal();
    await openRule(portal);
    setText('Name', 'NIGHTLY');
    expect(await saveRule(portal)).toMatchObject({ ruleName: 'NIGHTLY' });
  });

  it('is not a name that was like another one before', async () => {
    const other = makeRule({ id: 2, ruleName: 'nightly', details: { chatId: '-1002' } });
    const portal = createReportPortal({ rules: [makeRule(), other] });
    await openRule(portal);
    setText('Chat', '-1003');
    expect(await saveRule(portal)).toMatchObject({ ruleName: 'Nightly' });
  });

  it('is a name that another rule has', async () => {
    const weekly = makeRule({ id: 2, ruleName: 'Weekly', details: { chatId: '-1002' } });
    const portal = createReportPortal({ rules: [makeRule(), weekly] });
    await openRule(portal);
    setText('Name', ' weekly');
    await userEvent.click(getButton('Save'));
    expect(screen.getByText('Another rule has this name')).toBeTruthy();
    expect(document.activeElement).toBe(getField('Name'));
    expect(portal.getSent('put', RULES)).toEqual([]);
    setText('Name', 'Monthly');
    expect(await saveRule(portal)).toMatchObject({ ruleName: 'Monthly' });
  });
});

describe('the parts of the form', () => {
  it('tell of a mistake in the condition beside the button too', async () => {
    await openRule(createReportPortal({ rules: [makeRule({ details: { condition: 'broken' } })] }));
    await waitFor(() => expect(getButton('Save').disabled).toBe(false));
    expect(screen.getByText('To correct:')).toBeTruthy();
    await userEvent.click(getButton('Save'));
    expect(document.activeElement).toBe(getField('Condition'));
  });

  it('stay in place while a button that leaves the form is pressed', async () => {
    await openRule(createReportPortal());
    await userEvent.type(getField('Launches'), 'Web');
    const user = userEvent.setup();
    await user.pointer({ keys: '[MouseLeft>]', target: getButton('Back to the rules') });
    expect(screen.queryByRole('button', { name: 'Web ×' })).toBeNull();
    await user.pointer({ keys: '[/MouseLeft]', target: getButton('Back to the rules') });
    expect(getButton('Leave without saving')).toBeTruthy();
  });

  it('show a typed token only when asked', async () => {
    await openRule(createReportPortal());
    expect(getField('Bot token').type).toBe('password');
    await userEvent.click(getButton('Show'));
    expect(getField('Bot token').type).toBe('text');
    await userEvent.click(getButton('Hide'));
    expect(getField('Bot token').type).toBe('password');
  });

  it('ask how attributes are matched only when there are several', async () => {
    await openRule(createReportPortal({ rules: [makeRule({ attributes: [{ value: 'dev' }] })] }));
    expect(screen.queryByLabelText('How attributes are matched')).toBeNull();
    await userEvent.type(getField('Value'), 'prod{Enter}');
    expect(getField('How attributes are matched')).toBeTruthy();
  });

  it('wait for the comparison of the server where the rule has none of its own', async () => {
    const values = { 'attributes.a': '1', 'attributes.platform': 'mac' };
    const rules = [makeRule({ details: { comparedBy: undefined } })];
    const portal = createReportPortal({ rules, values });
    portal.control.holds = ({ url }) => url.endsWith('previewMessage');
    await openSettings(portal);
    await userEvent.click(getButton('Edit'));
    await findField('Name');
    await openTab('More');
    const compared = getField('Compare with the previous launch of the same');
    expect(compared.disabled).toBe(true);
    await waitFor(() => expect(portal.held).not.toHaveLength(0));
    portal.control.holds = () => false;
    portal.release();
    await waitFor(() => expect(compared.disabled).toBe(false));
    expect(getButton('platform ×')).toBeTruthy();
  });
});

describe('an offered value', () => {
  it('is taken at once from the list, but not when it is only typed', async () => {
    await openRule(createReportPortal({ launchNames: ['Web', 'Web 2'] }));
    await openTab('More');
    await openTab('Sending');
    await userEvent.type(getField('Launches'), 'Web');
    expect(screen.queryByRole('button', { name: 'Web ×' })).toBeNull();
    /** This is how Chrome reports a value picked from the list: without inputType. */
    setText('Launches', 'Web 2');
    expect(getButton('Web 2 ×')).toBeTruthy();
    expect(getField('Launches').value).toBe('');
  });

  /** This is how Firefox and Safari report a value picked from the list. */
  it('is taken when the browser says that it has replaced the text', async () => {
    await openRule(createReportPortal({ launchNames: ['Web'] }));
    await openTab('Sending');
    const target = { value: 'Web' };
    fireEvent.input(getField('Launches'), { target, inputType: 'insertText' });
    expect(screen.queryByRole('button', { name: 'Web ×' })).toBeNull();
    setText('Launches', '');
    fireEvent.input(getField('Launches'), { target, inputType: 'insertReplacementText' });
    expect(getButton('Web ×')).toBeTruthy();
  });

  it('is searched for anew when only the key is another', async () => {
    const portal = createReportPortal({ attributeValues: ['linux'] });
    await openRule(portal);
    setText('Launch attributes: key', 'os');
    await userEvent.type(getField('Value'), 'li');
    const getSearches = () =>
      portal.requests.filter(({ url }) => url.includes('attribute/values')).map(({ url }) => url);
    await waitFor(() => expect(getSearches()).toHaveLength(1));
    setText('Launch attributes: key', 'platform');
    await waitFor(() => expect(getSearches()).toHaveLength(2));
    expect(getSearches()[1]).toContain('filter.eq.attributeKey=platform');
  });
});

describe('what the form saves', () => {
  it('has no name of a launch and no attribute twice', async () => {
    const portal = createReportPortal();
    await openRule(portal);
    await userEvent.type(getField('Launches'), 'Web{Enter}Web{Enter}');
    await userEvent.type(getField('Value'), 'dev{Enter}');
    await userEvent.type(getField('Value'), 'dev{Enter}');
    expect(await saveRule(portal)).toMatchObject({
      launchNames: ['Web'],
      attributes: [{ value: 'dev' }],
    });
  });

  it('has the options, the way attributes are matched, a trimmed name and no negative time', async () => {
    const attributes = [{ value: 'dev' }, { value: 'prod' }];
    const portal = createReportPortal({ rules: [makeRule({ attributes })] });
    await openRule(portal);
    await userEvent.type(getField('Options of Telegram'), 'message_thread_id:12{Enter}');
    await userEvent.selectOptions(getField('How attributes are matched'), 'OR');
    setText('Name', '  Evening ');
    setText('Wait for it at most, minutes', '-5');
    expect(await saveRule(portal)).toMatchObject({
      ruleName: 'Evening',
      attributesOperator: 'OR',
      ruleDetails: { telegramOptions: { message_thread_id: 12 }, analysisLimitMinutes: 0 },
    });
  });

  it('has names of any kind as they are', async () => {
    const name = `${'long_'.repeat(50)}🚀<b>&"'`;
    const ruleName = '🟢'.repeat(55);
    const portal = createReportPortal({
      rules: [makeRule({ ruleName, launchNames: [name] })],
      launches: [makeLaunch(1, { name })],
    });
    await openRule(portal);
    expect(screen.getByRole('option', { name: `${name} #1` })).toBeTruthy();
    /** ReportPortal does not store longer names. */
    expect(getField('Name').maxLength).toBe(55);
    setText('Chat', '-1002');
    expect(await saveRule(portal)).toMatchObject({ ruleName, launchNames: [name] });
  });

  it('is nothing when the changes are discarded', async () => {
    const portal = createReportPortal();
    await openRule(portal);
    setText('Name', 'Other');
    await userEvent.click(getButton('Back to the rules'));
    await userEvent.click(getButton('Leave without saving'));
    expect(await screen.findByText('Nightly')).toBeTruthy();
    expect(portal.getSent('put', RULES)).toEqual([]);
  });
});

describe('the condition', () => {
  it.each([
    [true, 'The launch in the preview meets this condition.'],
    [false, 'The launch in the preview does not meet this condition.'],
  ])('is told to be met: %s', async (isDue, text) => {
    const rules = [makeRule({ details: { condition: '1 > 0' } })];
    await openRule(createReportPortal({ rules, preview: { isDue } }));
    expect(screen.getByText(text)).toBeTruthy();
  });
});

describe('the message', () => {
  it('is sent only as it is shown', async () => {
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
    expect(portal.getSent('put', 'sendReport')).toMatchObject([
      { draft: { ruleName: 'Nightly', ruleDetails: { messageTemplate: 'Changed' } } },
    ]);
  });

  it('is tried with settings that are not saved, and the rule stays as it was', async () => {
    const portal = createReportPortal();
    await openRule(portal);
    setText('Chat', '-1002');
    /** fireEvent does not move the focus, so the field has not added its text yet. */
    setText('Options of Telegram', 'a:1');
    fireEvent.click(getButton(SEND));
    expect(await screen.findByText(/^Sent to the chat as a test/)).toBeTruthy();
    const [{ draft, ruleId }] = portal.getSent('put', 'sendReport');
    /** No rule has this id. An older version of the plugin refuses it and sends nothing. */
    expect(ruleId).toBe('draft');
    expect(draft).toMatchObject({
      ruleName: 'Nightly',
      ruleDetails: { chatId: '-1002', apiKey: '1:token', telegramOptions: { a: 1 } },
    });
    expect(portal.getSent('put', RULES)).toEqual([]);
    /** The result is about the chat that has got the message. */
    setText('Options of Telegram', 'a:2');
    expect(screen.queryByText(/^Sent to the chat as a test/)).toBeNull();
  });

  it('names the reason of Telegram for a rule without a name', async () => {
    const portal = createReportPortal();
    portal.state.refusal = 'chat not found';
    await openRule(portal);
    setText('Name', '');
    await userEvent.click(getButton(SEND));
    expect(await screen.findByText('Not sent. chat not found')).toBeTruthy();
  });

  it('is the same as before when a ready text is pressed again', async () => {
    const details = { messageTemplate: undefined, triage: true, triageReply: undefined };
    await openRule(createReportPortal({ rules: [makeRule({ details })] }));
    await openTab('Message');
    await userEvent.click(getButton('Full'));
    fireEvent.click(screen.getByText('English'));
    expect(isChanged()).toBe(false);
  });

  it('is sent by the rule itself while nothing is changed, so that it may get a reply', async () => {
    const portal = createReportPortal();
    await openRule(portal);
    await userEvent.click(getButton(SEND));
    expect(portal.getSent('put', 'sendReport')).toMatchObject([{ ruleId: '1', template: 'Hello' }]);
  });

  it('is not sent without a chat and a bot, and a new rule need not be saved for it', async () => {
    const portal = createReportPortal({ rules: [] });
    await openSettings(portal);
    await userEvent.click(getButton('Add a rule'));
    await screen.findByText(/characters$/);
    expect(screen.queryByRole('button', { name: SEND })).toBeNull();
    expect(screen.getByText(/^Enter the chat and the bot token/)).toBeTruthy();
    setText('Chat', '-1002');
    expect(screen.queryByRole('button', { name: SEND })).toBeNull();
    setText('Bot token', '1:new');
    expect(screen.queryByText(/^Enter the chat and the bot token/)).toBeNull();
    await userEvent.click(getButton(SEND));
    expect(portal.getSent('put', 'sendReport')).toMatchObject([
      { draft: { ruleDetails: { chatId: '-1002', apiKey: '1:new' } } },
    ]);
    expect(portal.getSent('post', RULES)).toEqual([]);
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

  it('gets a value at its end until the user has chosen a place', async () => {
    await openRule(createReportPortal());
    await openTab('Message');
    const template = getField('Message template');
    template.setSelectionRange(0, 0);
    await userEvent.click(getButton('name Desktop Tests'));
    expect(template.value).toBe('Hello{name}');
  });

  it('gets a value where the user has put the cursor', async () => {
    await openRule(createReportPortal());
    await openTab('Message');
    const template = getField('Message template');
    await userEvent.click(template);
    template.setSelectionRange(0, 0);
    await userEvent.click(getButton('name Desktop Tests'));
    expect(template.value).toBe('{name}Hello');
  });

  it('keeps its editor closed until the user has a text of their own', async () => {
    await openRule(createReportPortal({ rules: [makeRule({ details: { messageTemplate: '' } })] }));
    await openTab('Message');
    const fold = screen.getByText('Edit the text').closest('details') as HTMLDetailsElement;
    expect(fold.open).toBe(false);
    expect(getButton('Full').getAttribute('aria-pressed')).toBe('true');
    await userEvent.click(getButton('Короткое'));
    expect(getField('Message template').value).toContain('\n{attributes?}\n\nПрошло ');
    expect(getButton('Короткое').getAttribute('aria-pressed')).toBe('true');
    expect(getButton('Full').getAttribute('aria-pressed')).toBe('false');
    expect(fold.open).toBe(false);
    setText('Message template', 'Mine');
    await waitFor(() => expect(fold.open).toBe(true));
    await userEvent.click(getButton('Short'));
    expect(fold.open).toBe(true);
  });

  it('opens the editor of a saved text of the user, but not of a saved ready one', async () => {
    const isOpen = async (messageTemplate: string) => {
      await openRule(createReportPortal({ rules: [makeRule({ details: { messageTemplate } })] }));
      const { open } = screen.getByText('Edit the text').closest('details') as HTMLDetailsElement;
      cleanup();
      return open;
    };
    expect(await isOpen('Mine')).toBe(true);
    expect(await isOpen(SERVER_TEMPLATE)).toBe(false);
    expect(await isOpen(getSamples(SERVER_TEMPLATE)[3].template || '')).toBe(false);
  });

  it('opens the editor of a text of the user even when the server cannot show it', async () => {
    const portal = createReportPortal({
      rules: [makeRule({ details: { messageTemplate: 'Mine' } })],
    });
    portal.control.fails = ({ url }) => (url.endsWith('previewMessage') ? 'Busy' : '');
    await openSettings(portal);
    await userEvent.click(getButton('Edit'));
    const fold = (await screen.findByText('Edit the text')).closest('details');
    await waitFor(() => expect(fold?.open).toBe(true));
  });

  it('can be closed, takes a ready text then and gives the own one back with the focus', async () => {
    await openRule(
      createReportPortal({ rules: [makeRule({ details: { messageTemplate: 'Mine' } })] })
    );
    await openTab('Message');
    const fold = screen.getByText('Edit the text').closest('details') as HTMLDetailsElement;
    await waitFor(() => expect(fold.open).toBe(true));
    await userEvent.click(screen.getByText('Edit the text'));
    await waitFor(() => expect(fold.open).toBe(false));
    await userEvent.click(getButton('Short'));
    expect(fold.open).toBe(false);
    await userEvent.click(getButton('Bring back my text'));
    await waitFor(() => expect(document.activeElement).toBe(getField('Message template')));
    expect(getField('Message template').value).toBe('Mine');
    expect(screen.getByRole('group', { name: 'Message template: ready texts' })).toBeTruthy();
  });

  it('shows the default text to change a word in, and keeps the rule without a copy of it', async () => {
    const portal = createReportPortal({ rules: [makeRule({ details: { messageTemplate: '' } })] });
    await openRule(portal);
    const field = getField('Message template');
    expect(field.value).toBe(SERVER_TEMPLATE);
    setText('Message template', `${SERVER_TEMPLATE}!`);
    setText('Message template', SERVER_TEMPLATE);
    expect(isChanged()).toBe(false);
    /** The default does not come back while a new text is typed from the beginning. */
    setText('Message template', '');
    expect(field.value).toBe('');
    setText('Message template', 'Mine');
    expect((await saveRule(portal)).ruleDetails.messageTemplate).toBe('Mine');
  });

  it('can be sent as the default one in place of a saved text', async () => {
    const portal = createReportPortal();
    await openRule(portal);
    await openTab('Message');
    await userEvent.click(getButton('Full'));
    await waitFor(() => expect(getButton(SEND).disabled).toBe(false));
    await userEvent.click(getButton(SEND));
    expect(portal.getSent('put', 'sendReport')).toMatchObject([
      { draft: { ruleDetails: { messageTemplate: '' } } },
    ]);
  });

  it('is filled by every button with the text of its language', async () => {
    await openRule(createReportPortal());
    await openTab('Message');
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
    await screen.findByRole('tablist');
    await openTab('Message');
    expect(getButton('Full').disabled).toBe(true);
    expect(getButton('Полное').disabled).toBe(false);
    await waitFor(() => expect(portal.held).not.toHaveLength(0));
    portal.release();
    await waitFor(() => expect(getButton('Full').disabled).toBe(false));
  });
});
