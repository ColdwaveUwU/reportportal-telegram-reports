import { cleanup, configure } from '@testing-library/react';
import { afterEach, expect } from 'vitest';

import { strayRequests } from './reportPortal';

/** A form waits for the server and for pauses in typing. This takes long on a busy computer. */
configure({ asyncUtilTimeout: 5000 });

/** jsdom has the dialog element, but cannot open or close it. */
HTMLDialogElement.prototype.showModal = function showModal() {
  this.open = true;
};
HTMLDialogElement.prototype.close = function close() {
  this.open = false;
  this.dispatchEvent(new Event('close'));
};

afterEach(() => {
  cleanup();
  expect(strayRequests.splice(0)).toEqual([]);
});
