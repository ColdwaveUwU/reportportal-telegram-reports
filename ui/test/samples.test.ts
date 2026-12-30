import { readFileSync } from 'node:fs';

import { describe, expect, it } from 'vitest';

import {
  getReplySamples,
  getSamples,
  PASSED_SAMPLES,
} from '../src/components/settings/form/samples';

const FOLDER = '../src/main/resources/message-template';
const DEFAULT = readFileSync(`${FOLDER}/template.txt`, 'utf8');
const DEFAULT_REPLY = readFileSync(`${FOLDER}/reply.txt`, 'utf8');

/** The structure of a text without its words: the lines, keys, tags and icons. */
const getShape = (text = '') =>
  text.split('\n').map((line) => line.match(/\{[^}]*\}|<[^>]*>|\p{Extended_Pictographic}/gu));

describe('getSamples', () => {
  const [full, short, fullRussian, shortRussian] = getSamples(DEFAULT);

  it('takes the full English message from the server', () => {
    expect(full).toEqual({ title: 'Full', template: DEFAULT });
  });

  it('has the same messages in Russian, line by line', () => {
    expect(fullRussian.title).toBe('Полное');
    expect(getShape(fullRussian.template)).toEqual(getShape(DEFAULT));
    expect(shortRussian.title).toBe('Короткое');
    expect(getShape(shortRussian.template)).toEqual(getShape(short.template));
  });
});

describe('the ready messages about a passed launch', () => {
  it('begin with the one of the others, and are the same in both languages', () => {
    const [same, english, russian] = PASSED_SAMPLES;
    expect(same).toEqual({ title: 'Same as “Message”', template: '' });
    expect(getShape(russian.template)).toEqual(getShape(english.template));
  });
});

describe('getReplySamples', () => {
  it('has the reply of the server and the same in Russian, line by line', () => {
    const [english, russian] = getReplySamples(DEFAULT_REPLY);
    expect(english.template).toBe(DEFAULT_REPLY);
    expect(getShape(russian.template)).toEqual(getShape(DEFAULT_REPLY));
  });
});
