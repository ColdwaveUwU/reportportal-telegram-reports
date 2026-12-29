import { Portal } from '../types';

interface Question<Answer> {
  /**
   * Names the request. A new key starts a new request. No request is made while the key is null.
   */
  key: string | null;
  /**
   * The request starts when the key has not changed for this many milliseconds. Without a delay it
   * starts at once.
   */
  delay?: number;
  /** Makes the request. If it takes several calls, it can check isOutdated() and stop early. */
  ask: (isOutdated: () => boolean) => Promise<Answer>;
  onAnswer: (answer: Answer) => void;
  onFailure: (reason: unknown) => void;
}

/**
 * Makes a request whenever the key changes, and reports only the answer to the latest one. Older
 * answers are ignored, in whatever order they arrive. The callbacks belong to the render that
 * started the request, so they see the values it was made with.
 */
export const useLatestAnswer = <Answer>(
  { React }: Pick<Portal['lib'], 'React'>,
  { key, delay, ask, onAnswer, onFailure }: Question<Answer>
) => {
  React.useEffect(() => {
    if (key === null) {
      return undefined;
    }
    let isLeft = false;
    const start = () => {
      ask(() => isLeft)
        .then((answer) => {
          if (!isLeft) {
            onAnswer(answer);
          }
        })
        .catch((reason) => {
          if (!isLeft) {
            onFailure(reason);
          }
        });
    };
    const timer = delay === undefined ? undefined : setTimeout(start, delay);
    if (timer === undefined) {
      start();
    }
    return () => {
      isLeft = true;
      clearTimeout(timer);
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps -- only a new key starts a new request
  }, [key]);
};
