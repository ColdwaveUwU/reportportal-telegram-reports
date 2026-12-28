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
  /** Gets every answer, or null when there is none, with the launch and the condition it was asked for. */
  onPreview: ((preview: Preview | null, launchId: string, condition: string) => void) | null;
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
  onPreview,
}: MessagePreviewProps) => {
  const { useEffect, useState } = lib.React;
  const { fetch, URLS } = utils;
  const [preview, setPreview] = useState<Preview | null>(null);
  const [error, setError] = useState('');
  const [sending, setSending] = useState(false);
  const [result, setResult] = useState({ text: '', failed: false });
  const { messageTemplate = '', condition = '', comparedBy } = details;
  const previewed = JSON.stringify({ messageTemplate, condition, comparedBy });

  useEffect(() => {
    setResult({ text: '', failed: false });
    let outdated = false;
    const timer = setTimeout(() => {
      fetch<Preview>(URLS.pluginCommandCommon(project, 'telegram', 'previewMessage'), {
        method: 'put',
        data: {
          launchId,
          launchLink: getLaunchLink(project, launchId),
          messageTemplate,
          condition,
          comparedBy,
        },
      })
        .then((shown) => {
          if (!outdated) {
            setPreview(shown);
            setError('');
            onPreview?.(shown, launchId, condition);
          }
        })
        .catch((reason) => {
          if (!outdated) {
            setError(describeError(reason));
            onPreview?.(null, launchId, condition);
          }
        });
    }, DELAY);
    return () => {
      outdated = true;
      clearTimeout(timer);
    };
  }, [project, launchId, previewed, ruleId]);

  const send = () => {
    setSending(true);
    sendReport(utils, project, launchId, ruleId, messageTemplate)
      .then((text) => setResult({ text, failed: false }))
      .catch((reason) => setResult({ text: describeError(reason), failed: true }))
      .finally(() => setSending(false));
  };

  if (error) {
    return <p className={styles.problem}>{error}</p>;
  }
  if (!preview || !launchId) {
    return null;
  }
  return (
    <>
      <div className={styles.bubble}>
        <TelegramMessage html={preview.message} />
      </div>
      <p className={styles.note}>{preview.length} of 4096 characters</p>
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
          disabled={sending || Boolean(preview.problems.length)}
          onClick={send}
        >
          Send to the chat of the rule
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
