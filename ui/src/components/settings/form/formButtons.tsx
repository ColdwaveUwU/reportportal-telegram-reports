import type { MouseEvent } from 'react';

import common from '../../common/common.scss';
import shared from '../shared.scss';
import { RuleForm } from './useRuleForm';

/**
 * Keeps the focus in the field while the mouse button is down. A field that loses the focus can add
 * a line to the form. The pressed button would then move away before the click.
 */
const keepInPlace = (event: MouseEvent) => event.preventDefault();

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
