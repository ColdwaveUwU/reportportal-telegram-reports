import { describe, expect, it } from 'vitest';

import {
  getAttributeKey,
  getTypedKey,
  groupKeys,
  isInWholeKey,
  listAttributes,
  putKey,
} from '../src/components/settings/controls/templateKeys';

const TYPES = { PRODUCT_BUG: [{ locator: 'pb001', longName: 'Product Bug' }] };
const VALUES = {
  name: 'Desktop Tests',
  passingRate: '97.7%',
  statistics$executions$failed: '3',
  statistics$defects$product_bug$total: '2',
  statistics$defects$custom_group$total: '5',
  'attributes.branch': 'main',
  newFailures: '1',
  'previous.name': 'a',
  'previous.number': '1',
  'previous.link': 'b',
  'previous.status': 'c',
};

const getKeys = (text: string) =>
  Object.fromEntries(
    groupKeys(VALUES, TYPES, text).map(({ title, keys }) => [title, keys.map(({ key }) => key)])
  );

describe('groupKeys', () => {
  it('puts every value in its group, a few of the previous launch', () => {
    const groups = getKeys('');
    expect(groups.Launch).toEqual(['name']);
    expect(groups.Results).toEqual(['passingRate', 'statistics$executions$failed']);
    expect(groups.Attributes).toEqual(['attributes.branch']);
    expect(groups['Since the previous launch']).toEqual(['newFailures']);
    expect(groups['The previous launch: any value of a launch after “previous.”']).toHaveLength(3);
  });

  it('shows the defects of the project and those of a group ReportPortal does not list', () => {
    expect(getKeys('').Defects).toEqual([
      'statistics$defects$product_bug$total',
      'statistics$defects$product_bug$pb001',
      'statistics$defects$custom_group$total',
    ]);
  });

  it('searches in keys and in names of defect types', () => {
    expect(getKeys('product bug')).toEqual({ Defects: ['statistics$defects$product_bug$pb001'] });
    expect(getKeys('previous.')).toEqual({
      'The previous launch: any value of a launch after “previous.”': [
        'previous.name',
        'previous.number',
        'previous.link',
        'previous.status',
      ],
    });
  });
});

describe('a key at the cursor', () => {
  it('is told from the text around it', () => {
    expect(getTypedKey('Failed {stat', 12)).toBe('stat');
    expect(getTypedKey('Failed {#new', 12)).toBe('new');
    expect(getTypedKey('Failed {name} x', 15)).toBeNull();
    expect(isInWholeKey('{name}', 3)).toBe(true);
    expect(isInWholeKey('{na', 3)).toBe(false);
  });

  it('is replaced as a whole, with its mark and format kept', () => {
    expect(putKey('ab', [1, 1], 'name')).toEqual({ text: 'a{name}b', cursor: 7 });
    expect(putKey('a XX b', [2, 4], 'name').text).toBe('a {name} b');
    expect(putKey('{na', [3, 3], 'name').text).toBe('{name}');
    expect(putKey('{na?} x', [3, 3], 'number').text).toBe('{number?} x');
    expect(putKey('{start|HH:mm} x', [3, 3], 'endTime').text).toBe('{endTime|HH:mm} x');
    expect(putKey('{#fi', [4, 4], 'fixed').text).toBe('{#fixed}');
  });
});

describe('the attributes of a launch', () => {
  it('are told from the value that has all of them at once', () => {
    const values = { attributes: 'os:mac', 'attributes.os': 'mac', name: 'Web' };
    expect(listAttributes(values)).toEqual(['os']);
    expect(getAttributeKey('os')).toBe('attributes.os');
  });
});
