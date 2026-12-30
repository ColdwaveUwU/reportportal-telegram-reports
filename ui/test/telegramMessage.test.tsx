import { render } from '@testing-library/react';
import { expect, it } from 'vitest';

import { TelegramMessage } from '../src/components/common/telegramMessage';

const draw = (html: string) => render(<TelegramMessage html={html} />).container;

it('shows the entities Telegram does not know as they are written', () => {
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

it('shows only the text of a tag named as something every object has', () => {
  const message = draw('a<constructor>b</constructor>');
  expect(message.textContent).toBe('ab');
  expect(message.children).toHaveLength(0);
});

it.each([
  '<img src=x onerror="window.broken=1">',
  '<svg onload="window.broken=1"><a xlink:href="javascript:1">x</a></svg>',
  '<a href="javascript:window.broken=1" onclick="window.broken=1">x</a>',
  '<a href=" javascript:1">x</a><a href="data:text/html,x">y</a>',
  '<b style="position:fixed" id="telegram-name" class="x">x</b>',
  '<script>window.broken=1</script><iframe srcdoc="<b>x</b>"></iframe><style>*{}</style>',
  '<math><mtext><table><mglyph><style><img src=x onerror="window.broken=1">',
])('takes no markup of others: %s', (html) => {
  const message = draw(html);
  expect(message.querySelector('img, svg, script, iframe, style, math, table')).toBeNull();
  const names = Array.from(message.querySelectorAll('*')).flatMap((element) =>
    element.getAttributeNames()
  );
  expect(names).toEqual([]);
  expect(window).not.toHaveProperty('broken');
});
