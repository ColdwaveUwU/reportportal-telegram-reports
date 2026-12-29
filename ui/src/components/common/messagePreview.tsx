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
}

/** Requests the preview again when the user changes the settings. */
const usePreview = ({
  portal,
  details,
  launchId,
  isReply,
  question,
  onPreview,
}: Omit<MessagePreviewProps, 'ruleId'>) => {
  const { useState } = portal.lib.React;
  /** The last preview and the request it answers. */
  const [shown, setShown] = useState<{ asked: string; preview: Preview } | null>(null);
  const [error, setError] = useState('');
  /** Has only what the text depends on. Other changes must not cause a new request. */
  const asked = JSON.stringify([
    portal.project,
    launchId,
    question,
    getPreviewed(details, isReply),
  ]);

  useLatestAnswer(portal.lib, {
    key: asked,
    delay: PREVIEW_DELAY,
    ask: () => fetchPreview(portal, launchId, details, isReply),
    onAnswer: (preview) => {
      setShown({ asked, preview });
      setError('');
      onPreview?.(preview, launchId, details);
    },
    onFailure: (reason) => {
      setError(describeError(reason));
      onPreview?.(null, launchId, details);
    },
  });

  return { asked, shown, error };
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
      .then((text) => setResult({ sent, text, failed: false }))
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
 * Shows the message of a rule for a launch, with a button to send it. Without a launch it shows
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
}: MessagePreviewProps) => {
  const { asked, shown, error } = usePreview({
    portal,
    details,
    launchId,
    isReply,
    question,
    onPreview,
  });
  const { sending, send, getResult } = useSending({ portal, details, launchId, ruleId, isReply });

  if (error) {
    return <p className={common.problem}>{error}</p>;
  }
  if (!shown || !launchId) {
    return null;
  }
  const { preview } = shown;
  const result = getResult(shown.asked);
  return (
    <>
      <div className={common.bubble}>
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
      {preview.problems.map((problem) => (
        <p key={problem} className={`${common.note} ${common.problem}`}>
          Cannot be sent: {problem}
        </p>
      ))}
      {ruleId && (
        <button
          type="button"
          className={`${common.button} ${common.note}`}
          disabled={sending || shown.asked !== asked || Boolean(preview.problems.length)}
          onClick={() => send(asked)}
        >
          {isReply ? 'Send the reply' : 'Send to the chat of the rule'}
        </button>
      )}
      {result && (
        <p role="status" className={`${common.note} ${result.failed ? common.problem : ''}`}>
          {result.text}
        </p>
      )}
    </>
  );
};
