import common from '../common/common.scss';
import { copyText } from '../common/copyText';
import { Portal } from '../types';
import { Fold } from './controls/fold';
import { writeSetupGuide } from './setupGuide';

/** Offers the instructions for an AI assistant. It is closed until the user wants it. */
export const AssistantHelp = ({ portal }: { portal: Portal }) => {
  const { useState } = portal.lib.React;
  /** Null until the user presses the button. */
  const [isCopied, setCopied] = useState<boolean | null>(null);
  const guide = writeSetupGuide(portal);

  return (
    <Fold lib={portal.lib} title="Set up with an AI assistant" isNeeded={false}>
      <p className={common.field}>
        An assistant that can run commands sets the rules up for you: it asks what to report, shows
        the message and sends it only after your yes. Copy the instructions and paste them into its
        chat. They have the address and this project, but no API key and no bot token: the assistant
        says how to give them safely.
      </p>
      <button
        type="button"
        className={common.button}
        onClick={() => copyText(guide).then(setCopied)}
      >
        Copy the instructions
      </button>
      <p role="status" className={common.note}>
        {isCopied && 'Copied. Paste them into the chat with the assistant.'}
        {isCopied === false && 'The browser does not allow copying. Take them from here:'}
      </p>
      {isCopied === false && (
        <textarea
          aria-label="Instructions for the assistant"
          className={common.input}
          rows={8}
          readOnly
          value={guide}
          onFocus={({ currentTarget }) => currentTarget.select()}
        />
      )}
    </Fold>
  );
};
