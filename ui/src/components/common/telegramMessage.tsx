// eslint-disable-next-line @typescript-eslint/no-restricted-imports -- not a hook: it only builds elements
import { createElement, ReactNode } from 'react';

/**
 * How to show each tag. It is a Map, because a plain object also has names like "constructor", and
 * a template could have a tag with such a name.
 */
const TAGS = new Map(
  Object.entries({
    b: 'b',
    strong: 'strong',
    i: 'i',
    em: 'em',
    u: 'u',
    ins: 'ins',
    s: 's',
    strike: 's',
    del: 'del',
    a: 'a',
    code: 'code',
    pre: 'pre',
    blockquote: 'blockquote',
    span: 'span',
    'tg-spoiler': 'span',
    'tg-emoji': 'span',
    'tg-time': 'span',
  })
);

const toNodes = (parent: Node): ReactNode[] =>
  Array.from(parent.childNodes).map((node, index) => {
    if (!(node instanceof Element)) {
      return node.nodeType === Node.TEXT_NODE ? node.textContent : null;
    }
    const tag = TAGS.get(node.tagName.toLowerCase());
    if (!tag) {
      return toNodes(node);
    }
    const href = node.getAttribute('href') || '';
    const link =
      tag === 'a' && /^https?:\/\//i.test(href)
        ? { href, target: '_blank', rel: 'noopener noreferrer' }
        : {};
    // eslint-disable-next-line react/no-array-index-key -- the parts of a text have no state and no id
    return createElement(tag, { key: index, ...link }, ...toNodes(node));
  });

/** Telegram supports only four named entities. It shows any other one as plain text. */
const UNKNOWN_ENTITY = /&(?!(?:lt|gt|amp|quot);|#\d+;|#x[\da-f]+;)/gi;

/**
 * Shows the HTML of a message as Telegram would. Any project manager can write a template, so its
 * HTML is not trusted. Only Telegram tags and web links are kept, and the elements are built anew.
 */
export const TelegramMessage = ({ html }: { html: string }) => (
  <>
    {toNodes(
      new DOMParser().parseFromString(html.replace(UNKNOWN_ENTITY, '&amp;'), 'text/html').body
    )}
  </>
);
