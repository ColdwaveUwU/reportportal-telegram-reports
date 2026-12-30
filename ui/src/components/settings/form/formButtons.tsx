import common from '../../common/common.scss';
import shared from '../shared.scss';
import styles from './form.scss';
import { keepInPlace } from './keepInPlace';
import { RuleForm } from './useRuleForm';

interface FormButtonsProps {
  form: RuleForm;
  onLeave: () => void;
}

/**
 * The errors and the buttons at the end of the form. "Save" keeps the focus while the rule is being
 * saved.
 */
export const FormButtons = ({ form, onLeave }: FormButtonsProps) => {
  const { saved, error, busy, canSave, isDirty, save } = form;
  return (
    <>
      {error && (
        <p role="alert" className={`${common.field} ${common.problem} ${common.appear}`}>
          {error}
        </p>
      )}
      <div className={common.buttons}>
        <button
          type="button"
          className={`${common.button} ${shared.primary}`}
          disabled={!canSave}
          aria-disabled={busy}
          onMouseDown={keepInPlace}
          onClick={({ currentTarget }) => {
            currentTarget.focus();
            if (!busy) {
              save();
            }
          }}
        >
          {saved.id ? 'Save' : 'Create'}
        </button>
        <button
          type="button"
          className={common.button}
          disabled={busy}
          onMouseDown={keepInPlace}
          onClick={onLeave}
        >
          Back to the rules
        </button>
        {isDirty && <span className={styles.unsaved}>Unsaved changes</span>}
      </div>
    </>
  );
};
