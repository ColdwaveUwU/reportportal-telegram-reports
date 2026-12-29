import { Portal } from '../../types';
import controls from './controls.scss';

/** A ready text. The template is empty until the server has returned it. */
export interface Sample {
  title: string;
  template: string;
}

interface SampleButtonsProps {
  lib: Portal['lib'];
  template: string;
  samples: Sample[];
  onChange: (template: string) => void;
}

/**
 * Buttons that replace the text with a ready one. The previous text can be restored until the user
 * edits the ready one.
 */
export const SampleButtons = ({ lib, template, samples, onChange }: SampleButtonsProps) => {
  const { useState } = lib.React;
  const [replaced, setReplaced] = useState('');
  /**
   * The ready text that was inserted last. It is stored because the ready texts change with the
   * launch of the preview.
   */
  const [filled, setFilled] = useState('');
  const isSample = Boolean(filled) && template === filled;

  const fill = (text: string) => {
    if (!isSample) {
      setReplaced(template);
    }
    setFilled(text);
    onChange(text);
  };

  return (
    <div className={controls.names}>
      <span>Fill with a ready message:</span>
      {samples.map((sample) => (
        <button
          key={sample.title}
          type="button"
          className={controls.sample}
          disabled={!sample.template}
          onClick={() => fill(sample.template)}
        >
          {sample.title}
        </button>
      ))}
      {isSample && replaced && (
        <button type="button" className={controls.sample} onClick={() => onChange(replaced)}>
          Bring back my text
        </button>
      )}
    </div>
  );
};
