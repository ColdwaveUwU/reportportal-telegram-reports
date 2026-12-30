import { formatOptions, parseOptions } from '../../rules/options';
import { hasPassedMessage } from '../../rules/ruleSettings';
import { Attribute, Rule } from '../../rules/types';
import { addValue } from '../controls/addValue';

/**
 * The texts that the user has typed in the list fields but not added yet. They are saved with the
 * rule.
 */
export interface Drafts {
  launch: string;
  attribute: { key: string; value: string };
  comparedBy: string;
  option: string;
}

export const NO_DRAFTS: Drafts = {
  launch: '',
  attribute: { key: '', value: '' },
  comparedBy: '',
  option: '',
};

/**
 * Adds an attribute to a list. Returns the same list if the value is empty or the attribute is
 * already there.
 */
export const addAttribute = (attributes: Attribute[], draft: Drafts['attribute']) => {
  const key = draft.key.trim();
  const value = draft.value.trim();
  return value && !attributes.some((item) => (item.key || '') === key && item.value === value)
    ? [...attributes, key ? { key, value } : { value }]
    : attributes;
};

/** The rule with the drafts added. A blank message about passed launches is the same as none. */
export const addDrafts = (
  rule: Rule,
  { launch, attribute, comparedBy, option }: Drafts,
  comparedByDefault: string[] | undefined
): Rule => ({
  ...rule,
  launchNames: addValue(rule.launchNames, launch),
  attributes: addAttribute(rule.attributes, attribute),
  ruleDetails: {
    ...rule.ruleDetails,
    ...(!hasPassedMessage(rule.ruleDetails) && { passedTemplate: undefined }),
    ...(comparedBy.trim() && {
      comparedBy: addValue(rule.ruleDetails.comparedBy || comparedByDefault || [], comparedBy),
    }),
    ...(option.trim() && {
      telegramOptions: parseOptions(
        addValue(formatOptions(rule.ruleDetails.telegramOptions), option)
      ),
    }),
  },
});
