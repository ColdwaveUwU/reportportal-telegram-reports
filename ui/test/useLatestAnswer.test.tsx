import { renderHook } from '@testing-library/react';
import React from 'react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { useLatestAnswer } from '../src/components/common/useLatestAnswer';

interface Asked {
  key: string | null;
  isOutdated: () => boolean;
  answer: (answer: string) => void;
  refuse: (reason: string) => void;
}

/** Renders the hook. Every request waits until the test answers it. */
const draw = (first: string | null, delay?: number) => {
  const asked: Asked[] = [];
  const onAnswer = vi.fn();
  const onFailure = vi.fn();
  const { rerender, unmount } = renderHook(
    (key: string | null) =>
      useLatestAnswer<string>(
        { React },
        {
          key,
          delay,
          ask: (isOutdated) =>
            new Promise((answer, refuse) => {
              asked.push({ key, isOutdated, answer, refuse });
            }),
          onAnswer,
          onFailure,
        }
      ),
    { initialProps: first }
  );
  return { asked, onAnswer, onFailure, rerender, unmount };
};

const settle = () => vi.advanceTimersByTimeAsync(0);

describe('the latest answer', () => {
  beforeEach(() => {
    vi.useFakeTimers();
  });
  afterEach(() => {
    vi.useRealTimers();
  });

  it('is told once, and the question is not repeated while its key is the same', async () => {
    const { asked, onAnswer, rerender } = draw('a');
    rerender('a');
    expect(asked).toHaveLength(1);
    asked[0].answer('A');
    await settle();
    expect(onAnswer.mock.calls).toEqual([['A']]);
  });

  it('is the only one told, in whatever order they come', async () => {
    const { asked, onAnswer, onFailure, rerender } = draw('a');
    rerender('b');
    rerender('c');
    expect(asked.map(({ isOutdated }) => isOutdated())).toEqual([true, true, false]);
    asked[2].answer('C');
    asked[0].answer('A');
    asked[1].refuse('B');
    await settle();
    expect(onAnswer.mock.calls).toEqual([['C']]);
    expect(onFailure).not.toHaveBeenCalled();
  });

  it('may be a failure', async () => {
    const { asked, onFailure } = draw('a');
    asked[0].refuse('no');
    await settle();
    expect(onFailure.mock.calls).toEqual([['no']]);
  });

  it('is asked for only after the key has stayed the same for the delay', async () => {
    const { asked, rerender } = draw('a', 300);
    await vi.advanceTimersByTimeAsync(299);
    rerender('b');
    await vi.advanceTimersByTimeAsync(299);
    expect(asked).toEqual([]);
    await vi.advanceTimersByTimeAsync(1);
    expect(asked.map(({ key }) => key)).toEqual(['b']);
  });

  it('is not waited for without a key or when the page is left', async () => {
    const { asked, onAnswer, rerender, unmount } = draw(null);
    expect(asked).toEqual([]);
    rerender('a');
    rerender(null);
    asked[0].answer('A');
    rerender('b');
    unmount();
    asked[1].answer('B');
    await settle();
    expect(onAnswer).not.toHaveBeenCalled();
  });
});
