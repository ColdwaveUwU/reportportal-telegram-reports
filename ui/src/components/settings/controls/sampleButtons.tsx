import { Portal } from '../../types';
import controls from './controls.scss';

/** A ready text. The template is empty until the server has returned it. */
export interface Sample {
  title: string;
  template: string;
}

/** The first sample is the default of the server, so an empty text means it. */
export const findSample = (samples: Sample[], template: string) =>
  template.trim() ? samples.find((sample) => sample.template === template) : samples[0];

interface SampleButtonsProps {
  lib: Portal['lib'];
  /** What the texts are for. */
  label: string;
  template: string;
  samples: Sample[];
  onChange: (template: string) => void;
}

/**
 * Buttons that replace the text with a ready one. The button of the current text is pressed. The
 * previous text of the user can be restored until they edit the ready one.
 */
export const SampleButtons = ({ lib, label, template, samples, onChange }: SampleButtonsProps) => {
  const { useState } = lib.React;
  const [replaced, setReplaced] = useState('');
  const current = findSample(samples, template);

  const fill = (text: string) => {
    if (!current) {
      setReplaced(template);
    }
    onChange(text);
  };

  return (
    <div className={controls.names} role="group" aria-label={`${label}: ready texts`}>
      <span>Ready texts:</span>
      {samples.map((sample) => (
        <button
          key={sample.title}
          type="button"
          className={controls.sample}
          aria-pressed={sample === current}
          disabled={!sample.template}
          onClick={() => fill(sample.template)}
        >
          {sample.title}
        </button>
      ))}
      {current && replaced && (
        <button type="button" className={controls.sample} onClick={() => onChange(replaced)}>
          Bring back my text
        </button>
      )}
    </div>
  );
};
