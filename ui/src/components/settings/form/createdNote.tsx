import common from '../../common/common.scss';
import { isAutomatic } from '../../rules/ruleSettings';
import styles from './form.scss';
import { RuleForm } from './useRuleForm';

interface CheckState {
  /** Whether the chat and the bot have got a message from this form. */
  isSent: boolean;
  /** Whether there is a launch to send a message about. It is null while that is not known. */
  hasLaunches: boolean | null;
}

interface CreatedNoteProps {
  id: string;
  form: Pick<RuleForm, 'saved' | 'rule'>;
  check: CheckState;
  /** Whether the project switch of Telegram is on. */
  isTelegramOn: boolean;
}

const describeCheck = ({ isSent, hasLaunches }: CheckState) => {
  if (isSent) {
    return 'The chat and the bot work: a message is sent, look at the chat.';
  }
  if (hasLaunches === null) {
    return 'Check the chat and the bot: send a message.';
  }
  return hasLaunches
    ? 'Check the chat and the bot: press “Send to the chat of the rule” above the preview.'
    : 'There is no finished launch to check it with yet. When there is one, open the rule again and send a message.';
};

const describeReports = ({
  form,
  isTelegramOn,
}: Pick<CreatedNoteProps, 'form' | 'isTelegramOn'>) => {
  const { saved, rule } = form;
  const isOn = isAutomatic(rule.ruleDetails);
  if (isOn !== isAutomatic(saved.ruleDetails)) {
    return `Auto-report is switched ${isOn ? 'on' : 'off'} but not saved yet: press “Save”.`;
  }
  if (!isOn) {
    return 'The rule sends nothing by itself yet: tick Auto-report on the tab “Sending” and press “Save”.';
  }
  return isTelegramOn && rule.enabled
    ? 'Auto-report is on: the next launches are reported by themselves.'
    : 'Auto-report is on, but nothing is sent by itself now: the tab “Sending” says why.';
};

/** Leads through what is left to do with a rule that has just been created. */
export const CreatedNote = ({ id, form, check, isTelegramOn }: CreatedNoteProps) => (
  <div id={id} className={`${styles.created} ${common.appear}`}>
    <b className={common.label}>The rule is saved</b>
    <div role="status">
      <ol className={styles.steps}>
        <li>{describeCheck(check)}</li>
        <li>{describeReports({ form, isTelegramOn })}</li>
      </ol>
    </div>
  </div>
);
