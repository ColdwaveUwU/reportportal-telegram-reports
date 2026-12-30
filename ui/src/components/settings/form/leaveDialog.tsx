import common from '../../common/common.scss';
import { Portal } from '../../types';
import shared from '../shared.scss';
import styles from './form.scss';
import { useLeavingForm } from './useLeavingForm';
import { RuleForm } from './useRuleForm';

interface LeaveDialogProps {
  lib: Portal['lib'];
  form: Pick<RuleForm, 'saved' | 'canSave' | 'save'>;
  leaving: ReturnType<typeof useLeavingForm>;
}

/** Warns that the changes will be lost. Escape is the same as "Stay". */
export const LeaveDialog = ({ lib, form, leaving }: LeaveDialogProps) => {
  const { useLayoutEffect, useRef } = lib.React;
  const { asked, stay } = leaving;
  const dialog = useRef<HTMLDialogElement>(null);

  useLayoutEffect(() => {
    if (asked) {
      dialog.current?.showModal();
    }
  }, [asked]);

  if (!asked) {
    return null;
  }

  /** With a mistake in the form, the question goes away and the wrong field gets the focus. */
  const saveAndLeave = async () => {
    dialog.current?.close();
    if (await form.save()) {
      asked.go();
    }
  };

  return (
    <dialog
      ref={dialog}
      className={`${styles.question} ${common.appear}`}
      aria-labelledby="telegram-leave-title"
      aria-describedby="telegram-leave-text"
      /** The event comes a moment later. By then the window may be open with a newer question. */
      onClose={({ currentTarget }) => !currentTarget.open && stay(asked)}
    >
      <h3 id="telegram-leave-title" className={styles.title}>
        Leave without saving?
      </h3>
      <p id="telegram-leave-text" className={common.field}>
        The changes to this rule are not saved. If you leave now, they will be lost.
      </p>
      <div className={common.buttons}>
        <button
          type="button"
          className={`${common.button} ${shared.primary}`}
          disabled={!form.canSave}
          onClick={saveAndLeave}
        >
          {form.saved.id ? 'Save and leave' : 'Create and leave'}
        </button>
        <button
          type="button"
          className={common.button}
          onClick={() => {
            stay(asked);
            asked.go();
          }}
        >
          Leave without saving
        </button>
        <button type="button" className={common.button} onClick={() => dialog.current?.close()}>
          Stay
        </button>
      </div>
    </dialog>
  );
};
