import { sendDraft, sendReport } from '../../common/api';
import common from '../../common/common.scss';
import { RulePreview } from '../../common/rulePreview';
import { isAutomatic, pickMessage, RuleDetails } from '../../rules/ruleSettings';
import { getCheckedCondition } from '../../rules/sendCase';
import { Rule } from '../../rules/types';
import { DefectTypes, Portal } from '../../types';
import { TabList, TabPanel } from '../controls/tabs';
import shared from '../shared.scss';
import { AddressFields } from './addressFields';
import { CreatedNote } from './createdNote';
import styles from './form.scss';
import { FormButtons } from './formButtons';
import { LaunchChoice } from './launchChoice';
import { LaunchFields } from './launchFields';
import { LeaveDialog } from './leaveDialog';
import { MessageFields, PassedFields } from './messageFields';
import { MoreFields } from './moreFields';
import { RuleSummary } from './ruleSummary';
import { ScheduleFields } from './scheduleFields';
import { TriageFields } from './triageFields';
import { FormTab, getTabs, TABS, useFieldFocus } from './useFormTabs';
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

/** Two rules with the same address send with the same bot to the same place. */
const identifyAddress = ({ chatId, apiKey, telegramOptions }: RuleDetails) =>
  JSON.stringify([chatId, apiKey, telegramOptions]);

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
  const { values, attributeKeys, defaults, defaultTexts, isAnswered, getCondition, describe } =
    answers;
  /** The tabs need the launches, and these need the form. */
  const openTab = useRef<(tab: FormTab) => void>(() => {});
  const goTo = useFieldFocus(lib, (tab) => openTab.current(tab));
  const form = useRuleForm(lib, {
    saved,
    names: ruleNames,
    comparedByDefault: defaults.comparedBy,
    getCondition,
    onSave,
    onClose,
    goTo,
  });
  const leaving = useLeavingForm(lib, form.isDirty, onClose);
  const launches = useLaunches(portal, form.rule);
  const keys = { values, defectTypes };
  const shown = useShownMessage(lib, form.rule, launches);
  openTab.current = shown.openTab;
  const tab = shown.openedTab;
  const shownDetails = pickMessage(form.details, shown.isPassedShown);
  const address = identifyAddress(form.whole.ruleDetails);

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
    const isDraft = !id || form.isDirty || shown.isForeign;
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
  useEffect(() => {
    title.current?.focus();
    /** The address is the same, but its token has been encrypted. */
    if (checkedAddress === address) {
      setCheckedAddress(identifyAddress(saved.ruleDetails));
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps -- only when the rule has been created
  }, [saved.id]);

  /** After a failed attempt to save, the error is more important. */
  const isNoteShown = isCreated && !form.error;

  return (
    <div className={shared.page}>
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
      <TabList
        lib={lib}
        name={TABS}
        label="Settings of the rule"
        tabs={getTabs(form, isTelegramOn)}
        chosen={tab}
        onChoose={shown.openTab}
      />
      <div className={styles.editor}>
        <div className={styles.column}>
          <fieldset className={styles.fields} aria-labelledby={TITLE} disabled={form.busy}>
            <TabPanel name={TABS} id="main" chosen={tab}>
              <AddressFields lib={lib} form={form} tokenSource={tokenSource} />
            </TabPanel>
            <TabPanel name={TABS} id="sending" chosen={tab}>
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
            </TabPanel>
            <TabPanel name={TABS} id="message" chosen={tab}>
              <MessageFields
                lib={lib}
                form={form}
                keys={keys}
                defaultTemplate={defaultTexts.message}
                isAnswered={isAnswered}
              />
            </TabPanel>
            <TabPanel name={TABS} id="passed" chosen={tab}>
              <PassedFields lib={lib} form={form} keys={keys} />
            </TabPanel>
            <TabPanel name={TABS} id="triage" chosen={tab}>
              <TriageFields
                lib={lib}
                form={form}
                keys={keys}
                defaultReply={defaultTexts.reply}
                isAnswered={isAnswered}
              />
            </TabPanel>
            <TabPanel name={TABS} id="more" chosen={tab}>
              <MoreFields
                portal={portal}
                form={form}
                defaults={defaults}
                attributeKeys={attributeKeys}
              />
            </TabPanel>
          </fieldset>
          <div className={styles.end}>
            <RuleSummary lib={lib} form={form} messageProblem={answers.problem} goTo={goTo} />
            <FormButtons form={form} onLeave={leaving.back} />
          </div>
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
            reply={tab === 'triage' ? 'above' : 'none'}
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
    </div>
  );
};
