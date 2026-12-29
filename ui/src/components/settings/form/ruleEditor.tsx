import common from '../../common/common.scss';
import { RulePreview } from '../../common/rulePreview';
import { Rule } from '../../rules/types';
import { DefectTypes, Portal } from '../../types';
import shared from '../shared.scss';
import { AddressFields } from './addressFields';
import styles from './form.scss';
import { FormButtons } from './formButtons';
import { LaunchChoice } from './launchChoice';
import { LaunchFields } from './launchFields';
import { MessageFields } from './messageFields';
import { MoreFields } from './moreFields';
import { ScheduleFields } from './scheduleFields';
import { TriageFields } from './triageFields';
import { useLaunches } from './useLaunches';
import { usePreviewAnswers } from './usePreviewAnswers';
import { useRuleForm } from './useRuleForm';

const TITLE = 'telegram-rule-title';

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
  project: ProjectFacts;
  onSave: (rule: Rule) => Promise<void>;
  onClose: () => void;
}

/** The form of a rule, with a preview of its message next to it. */
export const RuleEditor = ({
  portal,
  saved,
  tokenSource,
  project: { ruleNames, launchNames, defectTypes, isTelegramOn },
  onSave,
  onClose,
}: RuleEditorProps) => {
  const { lib } = portal;
  const { useEffect, useRef } = lib.React;
  const title = useRef<HTMLHeadingElement>(null);
  const answers = usePreviewAnswers(lib);
  const { values, attributeKeys, defaults, defaultTexts, getCondition } = answers;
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

  /** The button that opened the form has disappeared, so the focus moves to the title. */
  useEffect(() => title.current?.focus(), []);

  return (
    <div className={`${shared.page} ${styles.editor}`}>
      <div className={styles.column}>
        <h3 id={TITLE} ref={title} tabIndex={-1} className={styles.title}>
          {saved.id ? saved.ruleName : 'New rule'}
        </h3>
        <fieldset className={styles.fields} aria-labelledby={TITLE} disabled={form.busy}>
          <AddressFields lib={lib} form={form} tokenSource={tokenSource} />
          <ScheduleFields lib={lib} form={form} keys={keys} isTelegramOn={isTelegramOn} />
          <LaunchFields
            portal={portal}
            form={form}
            launchNames={launchNames}
            attributeKeys={attributeKeys}
          />
          <MessageFields lib={lib} form={form} keys={keys} defaultTemplate={defaultTexts.message} />
          <TriageFields lib={lib} form={form} keys={keys} defaultReply={defaultTexts.reply} />
          <MoreFields
            portal={portal}
            form={form}
            defaults={defaults}
            attributeKeys={attributeKeys}
          />
        </fieldset>
        <FormButtons form={form} />
      </div>
      <div className={`${styles.column} ${styles.preview}`}>
        <LaunchChoice state={launches} launchNames={form.rule.launchNames} />
        <RulePreview
          portal={portal}
          details={form.details}
          launchId={launches.launchId}
          senders={{ message: messageSender, reply: form.getSenderId('triageReply') }}
          onPreview={answers.take}
        >
          {!messageSender && (
            <p className={common.note}>Save the rule to send this message to its chat.</p>
          )}
        </RulePreview>
      </div>
    </div>
  );
};
