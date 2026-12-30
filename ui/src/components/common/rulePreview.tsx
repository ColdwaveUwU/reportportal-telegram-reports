import type { ReactNode } from 'react';

import { hasTriage, RuleDetails } from '../rules/ruleSettings';
import { Portal } from '../types';
import common from './common.scss';
import { MessagePreview, OnPreview, Sender } from './messagePreview';

interface RulePreviewProps {
  portal: Portal;
  details: RuleDetails;
  launchId: string;
  /** The settings with one message left in them, see pickMessage. By default the server picks it. */
  shown?: RuleDetails;
  /** What sends each text. */
  senders: { message: Sender | null; reply: Sender | null };
  /** If this changes, the previews are requested again, even when the settings are the same. */
  question?: string;
  /** Where to show the reply, if the rule has a triage. A long message would hide a reply below it. */
  reply?: 'above' | 'below' | 'none';
  onPreview?: OnPreview | null;
  /** Called when Telegram has accepted the message, but not the reply. */
  onSent?: (() => void) | null;
  /** Shown above the message. */
  children?: ReactNode;
}

/** Shows the message of a rule. If the rule has a triage, also shows the reply that follows it. */
export const RulePreview = ({
  portal,
  details,
  launchId,
  shown = details,
  senders,
  question = '',
  reply = 'below',
  onPreview = null,
  onSent = null,
  children = null,
}: RulePreviewProps) => {
  const answer = hasTriage(details) && launchId && (
    <div className={reply === 'above' ? common.field : common.answer}>
      <span className={common.label}>The reply after the triage</span>
      <MessagePreview
        portal={portal}
        details={details}
        launchId={launchId}
        sender={senders.reply}
        isReply
        question={question}
      />
    </div>
  );
  return (
    <>
      {reply === 'above' && answer}
      {reply === 'above' && answer && <span className={common.label}>The message before it</span>}
      {children}
      <MessagePreview
        portal={portal}
        details={shown}
        launchId={launchId}
        sender={senders.message}
        isReply={false}
        question={question}
        onPreview={onPreview}
        onSent={onSent}
      />
      {reply === 'below' && answer}
    </>
  );
};
