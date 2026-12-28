import { sendReport } from './api';
import styles from './common.scss';
import { TelegramMessage } from './telegramMessage';
import { ExtensionProps, Preview, RuleDetails } from './types';
import { describeError, getLaunchLink } from './utils';

const DELAY = 400;

interface MessagePreviewProps {
  lib: ExtensionProps['lib'];
  utils: ExtensionProps['utils'];
  project: string;
  details: RuleDetails;
  launchId: string;
  /** The rule whose chat the shown message can be sent to; there is no button without it. */
  ruleId: string;
  /** Whether the reply of the rule is shown and not its message. */
  isReply: boolean;
  /** Gets every answer, or null when there is none, with the launch and the settings it was asked for. */
  onPreview: ((preview: Preview | null, launchId: string, details: RuleDetails) => void) | null;
}

/**
 * Shows the message of a rule for a launch, follows the settings as they are typed and sends what is shown. Without a
 * launch it shows nothing, but the settings are checked and the names of the values are known.
 */
export const MessagePreview = ({
  lib,
  utils,
  project,
  details,
  launchId,
  ruleId,
  isReply,
  onPreview,
}: MessagePreviewProps) => {
  const { useEffect, useState } = lib.React;
  const { fetch, URLS } = utils;
  /** The last answer, with what it was asked for. */
  const [shown, setShown] = useState<{ asked: string; preview: Preview } | null>(null);
  const [error, setError] = useState('');
  const [sending, setSending] = useState(false);
  const [result, setResult] = useState({ text: '', failed: false });
  /** Only what the shown text depends on: a change of the rest is no reason to ask again. */
  const { chatId, apiKey, automatic, telegramOptions, triageReply, ...ofMessage } = details;
  const { messageTemplate, condition, triageText, ...ofBoth } = ofMessage;
  const previewed = isReply ? { ...ofBoth, triageReply, reply: true } : ofMessage;
  const asked = JSON.stringify([project, launchId, ruleId, previewed]);

  useEffect(() => {
    setResult({ text: '', failed: false });
    let outdated = false;
    const timer = setTimeout(() => {
      fetch<Preview>(URLS.pluginCommandCommon(project, 'telegram', 'previewMessage'), {
        method: 'put',
        data: { ...previewed, launchId, launchLink: getLaunchLink(project, launchId) },
      })
        .then((preview) => {
          if (!outdated) {
            setShown({ asked, preview });
            setError('');
            onPreview?.(preview, launchId, details);
          }
        })
        .catch((reason) => {
          if (!outdated) {
            setError(describeError(reason));
            onPreview?.(null, launchId, details);
          }
        });
    }, DELAY);
    return () => {
      outdated = true;
      clearTimeout(timer);
    };
  }, [asked]);

  const send = () => {
    setSending(true);
    sendReport(
      utils,
      project,
      launchId,
      ruleId,
      isReply ? { text: triageReply || '' } : { template: messageTemplate || '' }
    )
      .then((text) => setResult({ text, failed: false }))
      .catch((reason) => setResult({ text: describeError(reason), failed: true }))
      .finally(() => setSending(false));
  };

  if (error) {
    return <p className={styles.problem}>{error}</p>;
  }
  if (!shown || !launchId) {
    return null;
  }
  const { preview } = shown;
  return (
    <>
      <div className={styles.bubble}>
        <TelegramMessage html={preview.message} />
      </div>
      <p className={styles.note}>
        {preview.length} of {preview.limit} characters
      </p>
      {preview.notes.map((note) => (
        <p key={note} className={styles.note}>
          {note}
        </p>
      ))}
      {preview.problems.map((problem) => (
        <p key={problem} className={`${styles.note} ${styles.problem}`}>
          Cannot be sent: {problem}
        </p>
      ))}
      {ruleId && (
        <button
          type="button"
          className={`${styles.button} ${styles.note}`}
          disabled={sending || shown.asked !== asked || Boolean(preview.problems.length)}
          onClick={send}
        >
          {isReply ? 'Send the reply' : 'Send to the chat of the rule'}
        </button>
      )}
      {result.text && (
        <p role="status" className={`${styles.note} ${result.failed ? styles.problem : ''}`}>
          {result.text}
        </p>
      )}
    </>
  );
};
