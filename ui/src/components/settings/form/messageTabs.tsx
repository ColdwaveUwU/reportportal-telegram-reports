import common from '../../common/common.scss';
import { hasPassedMessage, hasTriage } from '../../rules/ruleSettings';
import { Portal } from '../../types';
import { Tabs } from '../controls/tabs';
import { TextKeys } from '../controls/useKeyList';
import { MessageFields, PassedFields } from './messageFields';
import { TriageFields } from './triageFields';
import { usePreviewAnswers } from './usePreviewAnswers';
import { RuleForm } from './useRuleForm';
import { MessageKind } from './useShownMessage';

interface MessageTabsProps {
  lib: Portal['lib'];
  form: Pick<RuleForm, 'saved' | 'rule' | 'details' | 'changeDetails'>;
  keys: TextKeys;
  answers: Pick<ReturnType<typeof usePreviewAnswers>, 'defaultTexts' | 'isAnswered'>;
  chosen: MessageKind;
  onChoose: (kind: MessageKind) => void;
}

/** All the texts of a rule in one place. The preview shows the message of the open tab. */
export const MessageTabs = ({ lib, form, keys, answers, chosen, onChoose }: MessageTabsProps) => {
  const { defaultTexts, isAnswered } = answers;
  return (
    <div className={common.field}>
      <Tabs
        lib={lib}
        name="telegram-messages"
        label="Messages"
        chosen={chosen}
        onChoose={onChoose}
        tabs={[
          {
            id: 'message',
            title: 'Message',
            state: hasPassedMessage(form.details) ? 'except passed' : '',
            content: (
              <MessageFields
                lib={lib}
                form={form}
                keys={keys}
                defaultTemplate={defaultTexts.message}
                isAnswered={isAnswered}
              />
            ),
          },
          {
            id: 'passed',
            title: 'Passed launch',
            state: hasPassedMessage(form.details) ? 'own text' : '',
            content: <PassedFields lib={lib} form={form} keys={keys} />,
          },
          {
            id: 'triage',
            title: 'Triage and reply',
            state: hasTriage(form.details) ? 'on' : '',
            content: (
              <TriageFields
                lib={lib}
                form={form}
                keys={keys}
                defaultReply={defaultTexts.reply}
                isAnswered={isAnswered}
              />
            ),
          },
        ]}
      />
    </div>
  );
};
