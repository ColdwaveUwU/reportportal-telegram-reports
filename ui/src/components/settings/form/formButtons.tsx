import common from '../../common/common.scss';
import shared from '../shared.scss';
import { keepInPlace } from './keepInPlace';
import { RuleForm } from './useRuleForm';

/**
 * The errors and the buttons at the end of the form. "Save" keeps the focus while the rule is being
 * saved.
 */
export const FormButtons = ({ form }: { form: RuleForm }) => {
  const { saved, mistakes, error, busy, canSave, isDirty, save, close } = form;
  return (
    <>
      {mistakes.condition && <p className={common.problem}>The condition is not understood</p>}
      {error && (
        <p role="alert" className={common.problem}>
          {error}
        </p>
      )}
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
        onClick={close}
      >
        {isDirty ? 'Discard changes' : 'Back to the rules'}
      </button>
    </>
  );
};
