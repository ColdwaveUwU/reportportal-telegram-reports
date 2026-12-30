import common from '../../common/common.scss';
import { Portal } from '../../types';
import { ChipsInput } from '../controls/chipsInput';
import { Mistake } from '../controls/mistake';
import { AttributesInput } from './attributesInput';
import styles from './form.scss';
import { RuleForm } from './useRuleForm';

interface LaunchFieldsProps {
  portal: Portal;
  form: Pick<RuleForm, 'rule' | 'drafts' | 'mistakes' | 'change' | 'changeDrafts'>;
  /**
   * Suggestions: the launch names of the project, and the attribute keys of the launch in the
   * preview.
   */
  launchNames: string[];
  attributeKeys: string[];
}

/** The launch names and the attributes of the rule. */
export const LaunchFields = ({ portal, form, launchNames, attributeKeys }: LaunchFieldsProps) => {
  const { rule, drafts, mistakes, change, changeDrafts } = form;
  return (
    <>
      <div className={common.field}>
        <ChipsInput
          lib={portal.lib}
          id="telegram-launches"
          label="Launches"
          values={rule.launchNames}
          draft={drafts.launch}
          options={launchNames}
          placeholder={
            rule.launchNames.length ? 'Add a name' : 'All launches; type a name to choose'
          }
          onDraft={(launch) => changeDrafts({ launch })}
          onChange={(names) => change({ launchNames: names })}
        />
      </div>
      <div className={common.field}>
        <AttributesInput
          portal={portal}
          attributes={rule.attributes}
          keys={attributeKeys}
          draft={drafts.attribute}
          mistake={mistakes.attributes || ''}
          onDraft={(attribute) => changeDrafts({ attribute })}
          onChange={(attributes) => change({ attributes })}
        />
        <Mistake id="telegram-attribute-value" text={mistakes.attributes} />
        {rule.attributes.length > 1 && (
          <select
            aria-label="How attributes are matched"
            className={`${common.input} ${styles.operator}`}
            value={rule.attributesOperator}
            onChange={({ target }) => change({ attributesOperator: target.value })}
          >
            <option value="AND">The launch has all of them</option>
            <option value="OR">The launch has any of them</option>
          </select>
        )}
      </div>
    </>
  );
};
