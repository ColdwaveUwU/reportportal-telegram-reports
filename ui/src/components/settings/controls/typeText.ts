const isHalf = (char: string) => /^[\uD800-\uDBFF]$/.test(char);

/**
 * Finds the smallest part to replace to turn one text into another. An emoji consists of two
 * characters, and it is never split.
 */
const findChange = (before: string, after: string) => {
  const longest = Math.min(before.length, after.length);
  let start = 0;
  while (start < longest && before[start] === after[start]) {
    start += 1;
  }
  if (start && isHalf(before[start - 1])) {
    start -= 1;
  }
  let same = 0;
  while (
    same < longest - start &&
    before[before.length - 1 - same] === after[after.length - 1 - same]
  ) {
    same += 1;
  }
  if (same && isHalf(before[before.length - same - 1])) {
    same -= 1;
  }
  return { start, end: before.length - same, inserted: after.slice(start, after.length - same) };
};

/**
 * Changes the text of a field the way typing does, so that Ctrl+Z can undo it. The browser forgets
 * the undo history if the code sets the value directly. Returns false if the browser does not
 * support this. If it does, the field gets a normal "input" event.
 */
export const typeText = (field: HTMLTextAreaElement, text: string, cursor: number) => {
  const { start, end, inserted } = findChange(field.value, text);
  field.focus({ preventScroll: true });
  field.setSelectionRange(start, end);
  const isTyped =
    field.value === text ||
    Boolean(document.execCommand?.(inserted ? 'insertText' : 'delete', false, inserted));
  if (isTyped) {
    field.setSelectionRange(cursor, cursor);
  }
  return isTyped;
};
