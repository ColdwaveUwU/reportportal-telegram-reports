import { getPreviewed, RuleDetails } from '../rules/ruleSettings';
import { Portal, Preview } from '../types';
import { describeError } from '../utils';
import { fetchPreview } from './api';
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

export interface Sender {
  /** Names the chat and the bot. The result of another one is not shown. */
  id: string;
  /** Returns what to tell the user. */
  send: () => Promise<string>;
}

interface MessagePreviewProps {
  portal: Portal;
  details: RuleDetails;
  launchId: string;
  /** Sends the message as it is shown. If it is null, there is no button to send. */
  sender: Sender | null;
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
}: Omit<MessagePreviewProps, 'sender' | 'onSent'>) => {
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
    /** An answer without a launch has no message to show. */
    shown: shown?.launchId ? shown : null,
    problems: shown?.preview.problems || [],
    error: failure.asked === asked ? failure.error : '',
    hasFailed: Boolean(failure.error),
  };
};

/**
 * Sends the message. The result is shown only while the same text and the same chat are on the
 * screen.
 */
const useSending = ({
  portal,
  sender,
  onSent,
}: Pick<MessagePreviewProps, 'portal' | 'sender' | 'onSent'>) => {
  const { useState } = portal.lib.React;
  const [sending, setSending] = useState(false);
  const [result, setResult] = useState({ sent: '', text: '', failed: false });
  const identify = (shown: string) => JSON.stringify([sender?.id, shown]);

  const send = (shown: string) => {
    const sent = identify(shown);
    setSending(true);
    setResult({ sent, text: '', failed: false });
    sender
      ?.send()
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
    getResult: (shown: string) => (result.sent === identify(shown) && result.text ? result : null),
  };
};

/**
 * Shows the message of a rule for a launch. The button to send it and the result are above the
 * message, because a long message would push them off the screen. Without a launch it shows only what
 * is wrong with the settings.
 */
export const MessagePreview = ({
  portal,
  details,
  launchId,
  sender,
  isReply,
  question = '',
  onPreview = null,
  onSent = null,
}: MessagePreviewProps) => {
  const { text, shown, problems, error, hasFailed } = usePreview({
    portal,
    details,
    launchId,
    isReply,
    question,
    onPreview,
  });
  const { sending, send, getResult } = useSending({ portal, sender, onSent });

  if (error) {
    return <p className={common.problem}>{error}</p>;
  }
  const wrong = problems.map((problem) => (
    <p key={problem} className={common.problem}>
      Cannot be sent: {problem}
    </p>
  ));
  if (!launchId) {
    return <div>{wrong}</div>;
  }
  if (!shown || hasFailed) {
    return <p className={common.note}>The message is being prepared...</p>;
  }
  const { preview } = shown;
  const isStale = shown.text !== text;
  const result = getResult(shown.text);
  return (
    <>
      {sender && (
        <div className={common.field}>
          <button
            type="button"
            className={common.button}
            disabled={sending || isStale || Boolean(preview.problems.length)}
            onClick={() => send(text)}
          >
            {sending && 'Sending...'}
            {!sending && (isReply ? 'Send the reply' : 'Send to the chat of the rule')}
          </button>
          {result && (
            <p role="status" className={`${common.note} ${result.failed ? common.problem : ''}`}>
              {result.text}
            </p>
          )}
        </div>
      )}
      {wrong}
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
