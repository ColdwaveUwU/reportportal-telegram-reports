import common from '../../common/common.scss';
import { isAutomatic } from '../../rules/ruleSettings';
import { leavesPassedOut } from '../../rules/sendCase';
import { Portal } from '../../types';
import controls from '../controls/controls.scss';
import { KeyedText } from '../controls/keyedText';
import { TextKeys } from '../controls/useKeyList';
import styles from './form.scss';
import { getSamples, PASSED_SAMPLES } from './samples';
import { useDefaultText } from './useDefaultText';
import { RuleForm } from './useRuleForm';

interface FieldsProps {
  lib: Portal['lib'];
  form: Pick<RuleForm, 'saved' | 'rule' | 'details' | 'changeDetails'>;
  keys: TextKeys;
}

interface MessageFieldsProps extends FieldsProps {
  /** The default message of the server. It is empty until the server has returned it. */
  defaultTemplate: string;
  /** Whether the server has answered. Before that, the default message cannot be recognized. */
  isAnswered: boolean;
}

const SyntaxHint = () => (
  <p className={controls.hint}>
    Type <code>{'{'}</code> and a part of a name to find a value, Enter takes the first one.{' '}
    <code>{'{fixed?}'}</code> hides its line when the value is empty or 0,{' '}
    <code>{'[, fixed {fixed?}]'}</code> only the text in the brackets.{' '}
    <code>{'{startTime|dd.MM HH:mm Europe/Berlin}'}</code>, <code>{'{duration|H:mm}'}</code>,{' '}
    <code>{'{newFailures.list|20}'}</code>, <code>{'{status|PASSED=🟢|*=🔴}'}</code> say how to
    write it.
  </p>
);

export const MessageFields = ({
  lib,
  form,
  keys,
  defaultTemplate,
  isAnswered,
}: MessageFieldsProps) => {
  const { text, onChange } = useDefaultText(lib, {
    text: form.details.messageTemplate,
    saved: form.saved.ruleDetails.messageTemplate,
    byDefault: defaultTemplate,
    onChange: (messageTemplate) => form.changeDetails({ messageTemplate }),
  });
  return (
    <KeyedText
      lib={lib}
      id="telegram-template"
      label="Message template"
      text={text}
      placeholder="Leave empty for the default message"
      className={styles.template}
      keys={keys}
      isListed
      samples={getSamples(defaultTemplate)}
      fold={{ title: 'Edit the text', isReady: isAnswered }}
      onChange={onChange}
    >
      <SyntaxHint />
    </KeyedText>
  );
};

/** The message about a launch with the status PASSED. */
export const PassedFields = ({ lib, form, keys }: FieldsProps) => (
  <>
    <KeyedText
      lib={lib}
      id="telegram-passed"
      label="Template for passed launches"
      text={form.details.passedTemplate || ''}
      placeholder="Leave empty for the same message"
      className={styles.reply}
      keys={keys}
      isListed
      samples={PASSED_SAMPLES}
      fold={{ title: 'Edit the text for passed launches', isReady: true }}
      onChange={(text) => form.changeDetails({ passedTemplate: text || undefined })}
    >
      <SyntaxHint />
    </KeyedText>
    {isAutomatic(form.details) && leavesPassedOut(form.rule) && (
      <p className={common.note}>
        “When to send” waits for failures, so a message about a passed launch is usually sent only
        by hand.
      </p>
    )}
  </>
);
