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
  /** Shown under the message. */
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
  children = null,
}: RulePreviewProps) => (
  <>
    <MessagePreview
      portal={portal}
      details={details}
      launchId={launchId}
      ruleId={senders.message}
      isReply={false}
      question={question}
      onPreview={onPreview}
    />
    {children}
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
