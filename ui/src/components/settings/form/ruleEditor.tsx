import { sendDraft, sendReport } from '../../common/api';
import common from '../../common/common.scss';
import { RulePreview } from '../../common/rulePreview';
import { isAutomatic, pickMessage } from '../../rules/ruleSettings';
import { getCheckedCondition } from '../../rules/sendCase';
import { Rule } from '../../rules/types';
import { DefectTypes, Portal } from '../../types';
import shared from '../shared.scss';
import { AddressFields } from './addressFields';
import { CreatedNote } from './createdNote';
import styles from './form.scss';
import { FormButtons } from './formButtons';
import { LaunchChoice } from './launchChoice';
import { LaunchFields } from './launchFields';
import { LeaveDialog } from './leaveDialog';
import { MessageTabs } from './messageTabs';
import { MoreFields } from './moreFields';
import { RuleSummary } from './ruleSummary';
import { ScheduleFields } from './scheduleFields';
import { useLaunches } from './useLaunches';
import { useLeavingForm } from './useLeavingForm';
import { usePreviewAnswers } from './usePreviewAnswers';
import { useRuleForm } from './useRuleForm';
import { useShownMessage } from './useShownMessage';

const TITLE = 'telegram-rule-title';
const CREATED = 'telegram-rule-created';

/** What the form needs to know about the project. */
interface ProjectFacts {
  ruleNames: string[];
  launchNames: string[];
  defectTypes: DefectTypes;
  /** Whether the project switch of Telegram is on. */
  isTelegramOn: boolean;
}

interface RuleEditorProps {
  portal: Portal;
  saved: Rule;
  /** The rule that the bot token was copied from. It is empty if the token was not copied. */
  tokenSource: string;
  /** Whether the rule has just been created in this form. */
  isCreated: boolean;
  project: ProjectFacts;
  onSave: (rule: Rule) => Promise<void>;
  onClose: () => void;
}

interface SendingNoteProps {
  /** Whether the launch has another message than the shown one. */
  isForeign: boolean;
  /** Whether the message about a passed launch is shown. */
  isPassed: boolean;
  /** Whether there is a chat and a bot to send to. */
  canTry: boolean;
}

/** Tells what is unusual about the shown message. */
const SendingNote = ({ isForeign, isPassed, canTry }: SendingNoteProps) => (
  <>
    {isForeign && (
      <p className={common.field}>
        {isPassed
          ? 'No passed launch is loaded, so the text is shown for another one.'
          : 'All the loaded launches have passed, so the text is shown for one of them.'}
      </p>
    )}
    {!canTry && (
      <p className={common.field}>
        Enter the chat and the bot token to send this message as a test, even before the rule is
        saved.
      </p>
    )}
  </>
);

/** The form of a rule, with a preview of its message next to it. */
export const RuleEditor = ({
  portal,
  saved,
  tokenSource,
  isCreated,
  project: { ruleNames, launchNames, defectTypes, isTelegramOn },
  onSave,
  onClose,
}: RuleEditorProps) => {
  const { lib } = portal;
  const { useEffect, useRef, useState } = lib.React;
  /** The chat and the bot that have got a message from this form. */
  const [checkedAddress, setCheckedAddress] = useState('');
  const title = useRef<HTMLHeadingElement>(null);
  const answers = usePreviewAnswers(lib);
  const { values, attributeKeys, defaults, getCondition, describe } = answers;
  const form = useRuleForm(lib, {
    saved,
    names: ruleNames,
    comparedByDefault: defaults.comparedBy,
    getCondition,
    onSave,
    onClose,
  });
  const leaving = useLeavingForm(lib, form.isDirty, onClose);
  const launches = useLaunches(portal, form.rule);
  const keys = { values, defectTypes };
  const shown = useShownMessage(lib, form.rule, launches);
  const shownDetails = pickMessage(form.details, shown.isPassedShown);
  const { chatId, apiKey, telegramOptions } = form.whole.ruleDetails;
  const address = JSON.stringify([chatId, apiKey, telegramOptions]);

  /**
   * A changed rule is sent as a draft, so the user can try it without saving. A saved rule is sent
   * by itself, because only then can a reply find its message.
   */
  const getSender = (isReply: boolean) => {
    const { id } = saved;
    const { ruleName, ruleDetails } = form.whole;
    const { launchId } = launches;
    if (!form.canTry) {
      return null;
    }
    const isDraft = !id || form.isDirty || (shown.isForeign && !isReply);
    return {
      id: address,
      send: () =>
        isDraft
          ? sendDraft(
              portal,
              launchId,
              {
                ruleName,
                ruleDetails: isReply ? ruleDetails : pickMessage(ruleDetails, shown.isPassedShown),
              },
              isReply
            )
          : sendReport(
              portal,
              launchId,
              String(id),
              isReply
                ? { text: ruleDetails.triageReply || '' }
                : { template: shownDetails.messageTemplate || '' }
            ),
    };
  };

  /** A choice of ReportPortal is checked as a condition too, so that the form can tell the result. */
  const checked = isAutomatic(form.details) ? getCheckedCondition(form.rule) : undefined;

  /**
   * The button that opened the form has disappeared, so the focus moves to the title. After the rule
   * is created, the title leads to what is left to do.
   */
  useEffect(() => title.current?.focus(), [saved.id]);

  /** After a failed attempt to save, the error is more important. */
  const isNoteShown = isCreated && !form.error;

  return (
    <div className={`${shared.page} ${styles.editor}`}>
      <div className={styles.column}>
        <h3
          id={TITLE}
          ref={title}
          tabIndex={-1}
          className={styles.title}
          aria-describedby={isNoteShown ? CREATED : undefined}
        >
          {saved.id ? saved.ruleName : 'New rule'}
        </h3>
        {isNoteShown && (
          <CreatedNote
            id={CREATED}
            form={form}
            isTelegramOn={isTelegramOn}
            check={{
              isSent: checkedAddress === address,
              hasLaunches: launches.launches && launches.launches.length > 0,
            }}
          />
        )}
        <fieldset className={styles.fields} aria-labelledby={TITLE} disabled={form.busy}>
          <AddressFields lib={lib} form={form} tokenSource={tokenSource} />
          <ScheduleFields
            lib={lib}
            form={form}
            keys={keys}
            isTelegramOn={isTelegramOn}
            verdict={describe(checked || '', launches.launchId)}
            isVerdictShown={Boolean(checked && launches.launchId)}
          />
          <LaunchFields
            portal={portal}
            form={form}
            launchNames={launchNames}
            attributeKeys={attributeKeys}
          />
          <MessageTabs
            lib={lib}
            form={form}
            keys={keys}
            answers={answers}
            chosen={shown.kind}
            onChoose={shown.openTab}
          />
          <MoreFields
            portal={portal}
            form={form}
            defaults={defaults}
            attributeKeys={attributeKeys}
          />
        </fieldset>
        <RuleSummary lib={lib} form={form} />
        <FormButtons form={form} onLeave={leaving.back} />
        <LeaveDialog lib={lib} form={form} leaving={leaving} />
      </div>
      <div className={`${styles.column} ${styles.preview}`}>
        <LaunchChoice
          state={launches}
          launchNames={form.rule.launchNames}
          onChoose={shown.openLaunch}
        />
        <RulePreview
          portal={portal}
          details={form.details}
          shown={{ ...shownDetails, condition: checked ?? form.details.condition }}
          launchId={launches.launchId}
          reply={shown.kind === 'triage' ? 'above' : 'none'}
          senders={{ message: getSender(false), reply: getSender(true) }}
          onPreview={answers.take}
          onSent={() => setCheckedAddress(address)}
        >
          <SendingNote
            isForeign={shown.isForeign}
            isPassed={shown.isPassedShown}
            canTry={form.canTry}
          />
        </RulePreview>
      </div>
    </div>
  );
};
