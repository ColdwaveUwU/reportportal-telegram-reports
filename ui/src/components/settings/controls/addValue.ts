/** Adds a value to a list. Returns the same list if the value is empty or already there. */
export const addValue = (values: string[], text: string) => {
  const added = text.trim();
  return added && !values.includes(added) ? [...values, added] : values;
};
