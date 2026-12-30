import common from '../../common/common.scss';
import { RulePreview } from '../../common/rulePreview';
import { isAutomatic } from '../../rules/ruleSettings';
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
import { MessageFields } from './messageFields';
import { MoreFields } from './moreFields';
import { RuleSummary } from './ruleSummary';
import { ScheduleFields } from './scheduleFields';
import { TriageFields } from './triageFields';
import { useLaunches } from './useLaunches';
import { usePreviewAnswers } from './usePreviewAnswers';
import { useRuleForm } from './useRuleForm';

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
  /** Whether a message has been sent from this form. */
  const [isSent, setSent] = useState(false);
  const title = useRef<HTMLHeadingElement>(null);
  const answers = usePreviewAnswers(lib);
  const { values, attributeKeys, defaults, defaultTexts, getCondition, describe } = answers;
  const form = useRuleForm(lib, {
    saved,
    names: ruleNames,
    comparedByDefault: defaults.comparedBy,
    getCondition,
    onSave,
    onClose,
  });
  const launches = useLaunches(portal, form.rule);
  const keys = { values, defectTypes };
  const messageSender = form.getSenderId('messageTemplate');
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
              canSend: Boolean(messageSender),
              isSent,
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
          <MessageFields
            lib={lib}
            form={form}
            keys={keys}
            defaultTemplate={defaultTexts.message}
            isAnswered={answers.isAnswered}
          />
          <TriageFields lib={lib} form={form} keys={keys} defaultReply={defaultTexts.reply} />
          <MoreFields
            portal={portal}
            form={form}
            defaults={defaults}
            attributeKeys={attributeKeys}
          />
        </fieldset>
        <RuleSummary lib={lib} form={form} />
        <FormButtons form={form} />
      </div>
      <div className={`${styles.column} ${styles.preview}`}>
        <LaunchChoice state={launches} launchNames={form.rule.launchNames} />
        <RulePreview
          portal={portal}
          details={{ ...form.details, condition: checked ?? form.details.condition }}
          launchId={launches.launchId}
          senders={{ message: messageSender, reply: form.getSenderId('triageReply') }}
          onPreview={answers.take}
          onSent={() => setSent(true)}
        >
          {!messageSender && (
            <p className={common.note}>
              Press “{saved.id ? 'Save' : 'Create'}” first, then this message can be sent to the
              chat.
            </p>
          )}
        </RulePreview>
      </div>
    </div>
  );
};
