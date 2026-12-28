import { render } from '@testing-library/react';
import { expect, it } from 'vitest';

import { TelegramMessage } from '../src/components/common/telegramMessage';

const draw = (html: string) => render(<TelegramMessage html={html} />).container;

it('shows the entities Telegram does not know as they are written (13)', () => {
  expect(draw('&laquo;a&raquo; &lt;b&gt; &amp; &quot; &#123;&#x7d; x & y').textContent).toBe(
    '&laquo;a&raquo; <b> & " {} x & y'
  );
});

it('takes only the tags of Telegram and links of the web', () => {
  const message = draw(
    '<b>a</b><img src="x"><a href="https://x/?a=1&copy=2">b</a><a href="javascript:x">c</a>'
  );
  expect(message.querySelector('img')).toBeNull();
  expect(Array.from(message.querySelectorAll('a')).map((a) => a.getAttribute('href'))).toEqual([
    'https://x/?a=1&copy=2',
    null,
  ]);
});
