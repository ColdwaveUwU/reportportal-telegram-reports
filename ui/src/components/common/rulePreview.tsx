import type { ReactNode } from 'react';

import { hasTriage, RuleDetails } from '../rules/ruleSettings';
import { Portal } from '../types';
import common from './common.scss';
import { MessagePreview, OnPreview } from './messagePreview';

interface RulePreviewProps {
  portal: Portal;
  details: RuleDetails;
  launchId: string;
  /** The rule that sends each text. It is empty if the text cannot be sent as it is shown. */
  senders: { message: string; reply: string };
  /** If this changes, the previews are requested again, even when the settings are the same. */
  question?: string;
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
  senders,
  question = '',
  onPreview = null,
  onSent = null,
  children = null,
}: RulePreviewProps) => (
  <>
    {children}
    <MessagePreview
      portal={portal}
      details={details}
      launchId={launchId}
      ruleId={senders.message}
      isReply={false}
      question={question}
      onPreview={onPreview}
      onSent={onSent}
    />
    {hasTriage(details) && launchId && (
      <div className={common.answer}>
        <span className={common.label}>The reply after the triage</span>
        <MessagePreview
          portal={portal}
          details={details}
          launchId={launchId}
          ruleId={senders.reply}
          isReply
          question={question}
        />
      </div>
    )}
  </>
);
