import common from '../../common/common.scss';
import { getMistakeId } from '../../utils';

interface MistakeProps {
  /** The id of the field with the mistake. */
  id: string;
  text: string | undefined;
}

/** Shows the mistake of a field. The field refers to it by getMistakeId. */
export const Mistake = ({ id, text }: MistakeProps) =>
  text ? (
    <span
      role="status"
      id={getMistakeId(id, text)}
      className={`${common.problem} ${common.appear}`}
    >
      {text}
    </span>
  ) : null;
