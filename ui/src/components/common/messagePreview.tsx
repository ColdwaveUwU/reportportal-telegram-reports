import { sendReport } from './api';
import styles from './common.scss';
import { TelegramMessage } from './telegramMessage';
import { ExtensionProps, Preview } from './types';
import { describeError, getLaunchLink } from './utils';

const DELAY = 400;

interface MessagePreviewProps {
  lib: ExtensionProps['lib'];
  utils: ExtensionProps['utils'];
  project: string;
  template: string;
  launchId: string;
  /** The rule whose chat the shown message can be sent to; there is no button without it. */
  ruleId: string;
}

/** Shows the message of a template for a launch, follows the template as it is typed and sends what is shown. */
export const MessagePreview = ({
  lib,
  utils,
  project,
  template,
  launchId,
  ruleId,
}: MessagePreviewProps) => {
  const { useEffect, useState } = lib.React;
  const { fetch, URLS } = utils;
  const [preview, setPreview] = useState<Preview | null>(null);
  const [error, setError] = useState('');
  const [sending, setSending] = useState(false);
  const [result, setResult] = useState({ text: '', failed: false });

  useEffect(() => {
    setResult({ text: '', failed: false });
    if (!launchId) {
      setPreview(null);
      return undefined;
    }
    let outdated = false;
    const timer = setTimeout(() => {
      fetch<Preview>(URLS.pluginCommandCommon(project, 'telegram', 'previewMessage'), {
        method: 'put',
        data: { launchId, template, launchLink: getLaunchLink(project, launchId) },
      })
        .then((shown) => {
          if (!outdated) {
            setPreview(shown);
            setError('');
          }
        })
        .catch((reason) => !outdated && setError(describeError(reason)));
    }, DELAY);
    return () => {
      outdated = true;
      clearTimeout(timer);
    };
  }, [project, launchId, template, ruleId]);

  const send = () => {
    setSending(true);
    sendReport(utils, project, launchId, ruleId, template)
      .then((text) => setResult({ text, failed: false }))
      .catch((reason) => setResult({ text: describeError(reason), failed: true }))
      .finally(() => setSending(false));
  };

  if (error) {
    return <p className={styles.problem}>{error}</p>;
  }
  if (!preview) {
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
          Telegram will not accept it: {problem}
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
