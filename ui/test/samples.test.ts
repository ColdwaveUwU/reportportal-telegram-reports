import { readFileSync } from 'node:fs';

import { describe, expect, it } from 'vitest';

import { getSamples } from '../src/components/common/samples';

const DEFAULT = readFileSync('../src/main/resources/message-template/template.txt', 'utf8');

/** What a text has besides its words: the lines, the values, the tags and the icons. */
const getShape = (text: string) =>
  text.split('\n').map((line) => line.match(/\{[^}]*\}|<[^>]*>|\p{Extended_Pictographic}/gu));

describe('getSamples', () => {
  const [full, short, fullRussian, shortRussian] = getSamples({}, [], DEFAULT);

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
