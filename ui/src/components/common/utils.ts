export const describeError = (error: unknown) =>
  (error as { message?: string })?.message || 'The request failed';

export const getLaunchLink = (project: string, launchId: string) => {
  const { origin, pathname } = window.location;
  return `${origin}${pathname}#${project}/launches/all/${launchId}`;
};
