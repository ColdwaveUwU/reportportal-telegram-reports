import styles from './common.scss';

const NAMES = [
  'STATUS_ICON',
  'PROJECT_NAME',
  'LAUNCH_NAME',
  'LAUNCH_NUMBER',
  'LAUNCH_LINK',
  'LAUNCH_DURATION',
  'TOTAL',
  'PASSED',
  'FAILED',
  'SKIPPED',
  'PASS_RATE',
  'NEW_FAILED',
  'NEW_FAILED_LIST',
  'FIXED',
  'PREVIOUS_LAUNCH_NUMBER',
  'PREVIOUS_LAUNCH_LINK',
  'PRODUCT_BUG',
  'AUTOMATION_BUG',
  'SYSTEM_ISSUE',
  'TO_INVESTIGATE',
];

const placeholder = (name: string) => `\${${name}}`;

interface PlaceholderNamesProps {
  template: string;
  getTextArea: () => HTMLTextAreaElement | null;
  onChange: (template: string) => void;
}

/** The names a template may use; a click puts one where the cursor of the text area is. */
export const PlaceholderNames = ({ template, getTextArea, onChange }: PlaceholderNamesProps) => {
  const insert = (name: string) => {
    const textArea = getTextArea();
    const start = textArea?.selectionStart ?? template.length;
    const end = textArea?.selectionEnd ?? template.length;
    onChange(template.slice(0, start) + placeholder(name) + template.slice(end));
    const cursor = start + placeholder(name).length;
    setTimeout(() => {
      textArea?.focus();
      textArea?.setSelectionRange(cursor, cursor);
    });
  };

  return (
    <>
      <div className={styles.names}>
        {NAMES.map((name) => (
          <button key={name} type="button" className={styles.name} onClick={() => insert(name)}>
            {name}
          </button>
        ))}
      </div>
      <p className={styles.note}>
        <code>{placeholder('attribute:branch')}</code> is an attribute of the launch by its key.{' '}
        <code>{`${placeholder('#FAILED')}text${placeholder('/FAILED')}`}</code> is shown only when
        the value is not zero.
      </p>
    </>
  );
};
