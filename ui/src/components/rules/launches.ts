import { Attribute, Launch, Rule } from './types';

export const formatAttribute = ({ key, value }: Attribute) => (key ? `${key}:${value}` : value);

/**
 * Whether a launch has the name and the attributes that the rule asks for. The server uses the same
 * logic, and contract.json has test cases for both.
 */
export const isLaunchOfRule = (
  { launchNames, attributes, attributesOperator }: Rule,
  { name, attributes: own = [] }: Launch
) => {
  const has = ({ key, value }: Attribute) =>
    own.some((item) => item.value === value && (!key || item.key === key));
  const isNamed = !launchNames.length || launchNames.includes(name);
  const isMarked =
    !attributes.length ||
    (attributesOperator === 'OR' ? attributes.some(has) : attributes.every(has));
  return isNamed && isMarked;
};

/**
 * Builds a ReportPortal filter from the attributes of a rule. ReportPortal separates attributes by
 * commas, so an attribute with a comma is left out. The filter may then find more launches than the
 * rule matches.
 */
export const getAttributesFilter = ({ attributes, attributesOperator }: Rule) => {
  const isAny = attributesOperator === 'OR';
  const searched = attributes.map(formatAttribute).filter((text) => text && !text.includes(','));
  return searched.length && (!isAny || searched.length === attributes.length)
    ? `&filter.${isAny ? 'any' : 'has'}.compositeAttribute=${encodeURIComponent(
        searched.join(',')
      )}`
    : '';
};

/** Such a launch may have a message of its own. */
export const isPassed = (launch: Launch | undefined) => launch?.status === 'PASSED';
