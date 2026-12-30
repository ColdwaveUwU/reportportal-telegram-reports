import { getPreviewed, RuleDetails } from '../rules/ruleSettings';
import { Portal, Preview } from '../types';
import { describeError } from '../utils';
import { fetchPreview, sendReport } from './api';
import common from './common.scss';
import { TelegramMessage } from './telegramMessage';
import { useLatestAnswer } from './useLatestAnswer';

/** The preview is requested when the settings have not changed for this many milliseconds. */
export const PREVIEW_DELAY = 400;

/**
 * Called after every request, with the launch and the settings it was made for. The preview is null
 * if the request failed.
 */
export type OnPreview = (preview: Preview | null, launchId: string, details: RuleDetails) => void;

interface MessagePreviewProps {
  portal: Portal;
  details: RuleDetails;
  launchId: string;
  /** The rule that sends the message. If it is empty, there is no button to send. */
  ruleId: string;
  /** Whether to show the reply after the triage instead of the message. */
  isReply: boolean;
  /** If this changes, the preview is requested again, even when the settings are the same. */
  question?: string;
  onPreview?: OnPreview | null;
  /** Called when Telegram has accepted the message. */
  onSent?: (() => void) | null;
}

/** Requests the preview again when the user changes the settings. */
const usePreview = ({
  portal,
  details,
  launchId,
  isReply,
  question,
  onPreview,
}: Omit<MessagePreviewProps, 'ruleId' | 'onSent'>) => {
  const { useState } = portal.lib.React;
  /** The last preview, its launch and the text it answers. */
  const [shown, setShown] = useState<{ text: string; launchId: string; preview: Preview } | null>(
    null
  );
  const [failure, setFailure] = useState({ asked: '', error: '' });
  /**
   * Has only what the preview depends on. Other changes must not cause a new request. The condition
   * is checked by the same request, but the text is the same without it.
   */
  const { condition, ...texts } = getPreviewed(details, isReply);
  const text = JSON.stringify([portal.project, launchId, question, texts]);
  const asked = JSON.stringify([text, condition]);

  useLatestAnswer(portal.lib, {
    key: asked,
    delay: PREVIEW_DELAY,
    ask: () => fetchPreview(portal, launchId, details, isReply),
    onAnswer: (preview) => {
      setShown({ text, launchId, preview });
      setFailure({ asked: '', error: '' });
      onPreview?.(preview, launchId, details);
    },
    onFailure: (reason) => {
      setFailure({ asked, error: describeError(reason) });
      onPreview?.(null, launchId, details);
    },
  });

  return {
    text,
    /** An answer without a launch has nothing to show. */
    shown: shown?.launchId ? shown : null,
    error: failure.asked === asked ? failure.error : '',
    hasFailed: Boolean(failure.error),
  };
};

/**
 * Sends the message to the chat of the rule. The result is shown only while the same text and the
 * same rule are on the screen.
 */
const useSending = ({
  portal,
  details,
  launchId,
  ruleId,
  isReply,
  onSent,
}: Omit<MessagePreviewProps, 'question' | 'onPreview'>) => {
  const { useState } = portal.lib.React;
  const [sending, setSending] = useState(false);
  const [result, setResult] = useState({ sent: '', text: '', failed: false });
  const identify = (asked: string) => JSON.stringify([ruleId, asked]);

  const send = (asked: string) => {
    const sent = identify(asked);
    setSending(true);
    setResult({ sent, text: '', failed: false });
    sendReport(
      portal,
      launchId,
      ruleId,
      isReply ? { text: details.triageReply || '' } : { template: details.messageTemplate || '' }
    )
      .then((text) => {
        setResult({ sent, text, failed: false });
        onSent?.();
      })
      .catch((reason) => setResult({ sent, text: describeError(reason), failed: true }))
      .finally(() => setSending(false));
  };

  return {
    sending,
    send,
    getResult: (asked: string) => (result.sent === identify(asked) && result.text ? result : null),
  };
};

/**
 * Shows the message of a rule for a launch. The button to send it and the result are above the
 * message, because a long message would push them off the screen. Without a launch it shows
 * nothing. It still requests a preview then: the form needs the checks and the names of the values.
 */
export const MessagePreview = ({
  portal,
  details,
  launchId,
  ruleId,
  isReply,
  question = '',
  onPreview = null,
  onSent = null,
}: MessagePreviewProps) => {
  const { text, shown, error, hasFailed } = usePreview({
    portal,
    details,
    launchId,
    isReply,
    question,
    onPreview,
  });
  const { sending, send, getResult } = useSending({
    portal,
    details,
    launchId,
    ruleId,
    isReply,
    onSent,
  });

  if (error) {
    return <p className={common.problem}>{error}</p>;
  }
  if (!launchId) {
    return null;
  }
  if (!shown || hasFailed) {
    return <p className={common.note}>The message is being prepared...</p>;
  }
  const { preview } = shown;
  const isStale = shown.text !== text;
  const result = getResult(shown.text);
  return (
    <>
      {ruleId && (
        <div className={common.field}>
          <button
            type="button"
            className={common.button}
            disabled={sending || isStale || Boolean(preview.problems.length)}
            onClick={() => send(text)}
          >
            {isReply ? 'Send the reply' : 'Send to the chat of the rule'}
          </button>
          {result && (
            <p role="status" className={`${common.note} ${result.failed ? common.problem : ''}`}>
              {result.text}
            </p>
          )}
        </div>
      )}
      {preview.problems.map((problem) => (
        <p key={problem} className={common.problem}>
          Cannot be sent: {problem}
        </p>
      ))}
      <div className={`${common.bubble} ${isStale ? common.stale : ''}`} aria-busy={isStale}>
        <TelegramMessage html={preview.message} />
      </div>
      <p className={common.note}>
        {preview.length} of {preview.limit} characters
      </p>
      {preview.notes.map((note) => (
        <p key={note} className={common.note}>
          {note}
        </p>
      ))}
    </>
  );
};
