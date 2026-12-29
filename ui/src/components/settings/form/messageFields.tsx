import { Portal } from '../../types';
import controls from '../controls/controls.scss';
import { KeyedText } from '../controls/keyedText';
import { TextKeys } from '../controls/useKeyList';
import styles from './form.scss';
import { getSamples } from './samples';
import { RuleForm } from './useRuleForm';

interface MessageFieldsProps {
  lib: Portal['lib'];
  form: Pick<RuleForm, 'details' | 'comparedBy' | 'changeDetails'>;
  keys: TextKeys;
  /** The default message of the server. It is empty until the server has returned it. */
  defaultTemplate: string;
}

export const MessageFields = ({ lib, form, keys, defaultTemplate }: MessageFieldsProps) => (
  <KeyedText
    lib={lib}
    id="telegram-template"
    label="Message template"
    text={form.details.messageTemplate || ''}
    placeholder="Leave empty for the default message"
    className={styles.template}
    keys={keys}
    isListed
    samples={getSamples(keys.values, form.comparedBy || [], defaultTemplate)}
    onChange={(messageTemplate) => form.changeDetails({ messageTemplate })}
  >
    <p className={controls.hint}>
      Type <code>{'{'}</code> and a part of a name to find a value, Enter takes the first one.{' '}
      <code>{'{fixed?}'}</code> hides its line when the value is empty or 0,{' '}
      <code>{'[, fixed {fixed?}]'}</code> only the text in the brackets.{' '}
      <code>{'{startTime|dd.MM HH:mm Europe/Berlin}'}</code>, <code>{'{duration|H:mm}'}</code>,{' '}
      <code>{'{newFailures.list|20}'}</code>, <code>{'{status|PASSED=🟢|*=🔴}'}</code> say how to
      write it.
    </p>
  </KeyedText>
);
