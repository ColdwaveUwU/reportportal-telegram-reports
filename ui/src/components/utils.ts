import type { FocusEvent, KeyboardEvent } from 'react';

/**
 * Whether the user is still composing a word with an input method (IME). Enter and Tab belong to
 * the IME then. Safari does not set isComposing for the last key, but sends key code 229.
 */
export const isComposing = ({ nativeEvent }: KeyboardEvent) =>
  nativeEvent.isComposing || nativeEvent.keyCode === 229;

/**
 * Whether the focus moved to another element of the page. If the user switches to another window,
 * the field also gets "blur", but it stays the active element.
 */
export const isFieldLeft = ({ target }: FocusEvent) => document.activeElement !== target;

/**
 * The id of the element with the mistake of a field. The field names it in aria-describedby, so
 * that screen readers read the mistake too.
 */
export const getMistakeId = (id: string, mistake: string | undefined) =>
  mistake ? `${id}-mistake` : undefined;

export const describeError = (error: unknown) =>
  (error as { message?: string })?.message || 'The request failed';

export const getLaunchLink = (project: string, launchId: string) => {
  const { origin, pathname } = window.location;
  return `${origin}${pathname}#${project}/launches/all/${launchId}`;
};
