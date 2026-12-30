import type { InputHTMLAttributes, ReactNode } from 'react';

import common from '../../common/common.scss';
import { getMistakeId } from '../../utils';
import { Mistake } from './mistake';

interface TextFieldProps {
  id: string;
  label: string;
  value: string;
  mistake: string | undefined;
  /** The id of the help among the children. Empty if there is none. */
  helpId?: string;
  /** Other attributes of the input. */
  input?: InputHTMLAttributes<HTMLInputElement>;
  onChange: (value: string) => void;
  /** Shown between the input and the mistake. */
  children?: ReactNode;
}

/** A text input with a label and a mistake. */
export const TextField = ({
  id,
  label,
  value,
  mistake,
  helpId = '',
  input = {},
  onChange,
  children = null,
}: TextFieldProps) => (
  <div className={common.field}>
    <label htmlFor={id}>
      <span className={common.label}>{label}</span>
      <input
        // eslint-disable-next-line react/jsx-props-no-spreading -- passes the attributes of an input
        {...input}
        id={id}
        className={common.input}
        value={value}
        aria-invalid={Boolean(mistake)}
        aria-describedby={
          [getMistakeId(id, mistake), helpId].filter(Boolean).join(' ') || undefined
        }
        onChange={({ target }) => onChange(target.value)}
      />
    </label>
    {children}
    <Mistake id={id} text={mistake} />
  </div>
);
