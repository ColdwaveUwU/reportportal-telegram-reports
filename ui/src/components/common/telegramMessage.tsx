import { createElement, ReactNode } from 'react';

const TAGS: { [tag: string]: string } = {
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
};

const toNodes = (parent: Node): ReactNode[] =>
  Array.from(parent.childNodes).map((node, index) => {
    if (!(node instanceof Element)) {
      return node.nodeType === Node.TEXT_NODE ? node.textContent : null;
    }
    const tag = TAGS[node.tagName.toLowerCase()];
    if (!tag) {
      return toNodes(node);
    }
    const href = node.getAttribute('href') || '';
    const link =
      tag === 'a' && /^https?:\/\//i.test(href)
        ? { href, target: '_blank', rel: 'noopener noreferrer' }
        : {};
    // eslint-disable-next-line react/no-array-index-key
    return createElement(tag, { key: index, ...link }, ...toNodes(node));
  });

/** Telegram knows four named entities and shows any other as it is written. */
const UNKNOWN_ENTITY = /&(?!(?:lt|gt|amp|quot);|#\d+;|#x[\da-f]+;)/gi;

/**
 * Shows the HTML of a message. A template is written by any manager of the project, so only the tags of Telegram and
 * web links are taken from it, never the markup itself.
 */
export const TelegramMessage = ({ html }: { html: string }) => (
  <>
    {toNodes(
      new DOMParser().parseFromString(html.replace(UNKNOWN_ENTITY, '&amp;'), 'text/html').body
    )}
  </>
);
