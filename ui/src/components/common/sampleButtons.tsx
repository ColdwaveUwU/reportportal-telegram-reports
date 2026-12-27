import styles from './common.scss';
import { getSamples } from './samples';
import { ExtensionProps } from './types';

interface SampleButtonsProps {
  lib: ExtensionProps['lib'];
  template: string;
  onChange: (template: string) => void;
}

/** Fills the template with a ready message; the text it replaced can be brought back until the sample is edited. */
export const SampleButtons = ({ lib, template, onChange }: SampleButtonsProps) => {
  const samples = getSamples();
  const [replaced, setReplaced] = lib.React.useState('');
  const isSample = samples.some((sample) => sample.template === template);

  const fill = (text: string) => {
    if (!isSample) {
      setReplaced(template);
    }
    onChange(text);
  };

  return (
    <div className={styles.names}>
      <span>Fill with a ready message:</span>
      {samples.map((sample) => (
        <button
          key={sample.title}
          type="button"
          className={styles.sample}
          onClick={() => fill(sample.template)}
        >
          {sample.title}
        </button>
      ))}
      {isSample && replaced && (
        <button type="button" className={styles.sample} onClick={() => onChange(replaced)}>
          Bring back my text
        </button>
      )}
    </div>
  );
};
