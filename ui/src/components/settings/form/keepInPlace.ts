import type { MouseEvent } from 'react';

/**
 * Keeps the focus in the field while the mouse button is down. A field that loses the focus can add
 * a line to the form. The pressed button would then move away before the click.
 */
export const keepInPlace = (event: MouseEvent) => event.preventDefault();
