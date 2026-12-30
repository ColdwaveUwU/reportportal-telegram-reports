import { Portal } from '../../types';

interface DefaultText {
  /** The text in the rule. If it is empty, the server uses its default. */
  text: string | undefined;
  /** The text in the saved rule. */
  saved: string | undefined;
  /** The default of the server. It is empty until the server has returned it. */
  byDefault: string;
  onChange: (text: string) => void;
}

/**
 * Shows the default text in the field, so the user can change a word in it. The rule still has an
 * empty text until the user changes it, and then follows the default of a newer version too.
 */
export const useDefaultText = (
  { React }: Portal['lib'],
  { text, saved, byDefault, onChange }: DefaultText
) => {
  const { useState } = React;
  /** The default must not come back while the user is typing a new text from the beginning. */
  const [isCleared, setCleared] = useState(false);
  return {
    text: text || (isCleared ? '' : byDefault),
    /** A saved text cannot be replaced by an empty one without saving, so the default is written. */
    onChange: (typed: string) => {
      setCleared(!typed);
      onChange(typed === byDefault && !saved ? '' : typed);
    },
  };
};
