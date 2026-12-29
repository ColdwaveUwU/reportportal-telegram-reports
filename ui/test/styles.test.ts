import { readdirSync, readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';

import { expect, it } from 'vitest';

const FOLDER = 'src/components';

const files = readdirSync(FOLDER, { recursive: true }).map((name) => join(FOLDER, String(name)));
const findFiles = (ending: string) => files.filter((file) => file.endsWith(ending));
const findAll = (text: string, pattern: RegExp) => Array.from(text.matchAll(pattern));

/** The classes used in the code, as "folder/file.scss .class". */
const used = findFiles('.tsx').flatMap((file) => {
  const code = readFileSync(file, 'utf8');
  return findAll(code, /^import (\w+) from '(\S+\.scss)';$/gm).flatMap(([, name, path]) =>
    findAll(code, new RegExp(`\\b${name}\\.(\\w+)\\b(?!')`, 'g')).map(
      ([, className]) => `${join(dirname(file), path)} .${className}`
    )
  );
});

const written = findFiles('.scss').flatMap((file) =>
  findAll(readFileSync(file, 'utf8'), /^\s*\.(\w+)/gm).map(
    ([, className]) => `${file} .${className}`
  )
);

const sorted = (names: string[]) => Array.from(new Set(names)).sort();

/** A misspelled class is just undefined. The types and the other tests do not notice it. */
it('every class of the code is in its style sheet, and every class there is of use', () => {
  expect(used.length).toBeGreaterThan(50);
  expect(sorted(used)).toEqual(sorted(written));
});
