import { cleanup, configure } from '@testing-library/react';
import { afterEach } from 'vitest';

/** A form waits for the server and for the pauses in typing, which takes long on a busy machine. */
configure({ asyncUtilTimeout: 5000 });

/** jsdom has the element of a window but cannot open or close it. */
HTMLDialogElement.prototype.showModal = function showModal() {
  this.open = true;
};
HTMLDialogElement.prototype.close = function close() {
  this.open = false;
  this.dispatchEvent(new Event('close'));
};

afterEach(cleanup);
