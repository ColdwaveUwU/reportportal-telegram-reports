import styles from './common.scss';
import { getSamples } from './samples';
import { ExtensionProps, LaunchValues } from './types';

interface SampleButtonsProps {
  lib: ExtensionProps['lib'];
  template: string;
  /** The values of the launch chosen for the preview: a short message shows its attributes. */
  values: LaunchValues;
  /** The attributes the rule compares launches by. */
  comparedBy: string[];
  /** The default message of the server; empty until it is known. */
  defaultTemplate: string;
  onChange: (template: string) => void;
}

/** Fills the template with a ready message; the text it replaced can be brought back until the sample is edited. */
export const SampleButtons = ({
  lib,
  template,
  values,
  comparedBy,
  defaultTemplate,
  onChange,
}: SampleButtonsProps) => {
  const samples = getSamples(values, comparedBy, defaultTemplate);
  const [replaced, setReplaced] = lib.React.useState('');
  /** The ready message put last: they change with the launch of the preview, so it is not found among them later. */
  const [filled, setFilled] = lib.React.useState('');
  const isSample = Boolean(filled) && template === filled;

  const fill = (text: string) => {
    if (!isSample) {
      setReplaced(template);
    }
    setFilled(text);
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
          disabled={!sample.template}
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
