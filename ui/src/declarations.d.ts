/* Modified: part of reportportal-telegram-reports, based on plugin-telegram 1.1.0 by EPAM Systems. */
declare module '*.scss' {
  const content: { [className: string]: string };
  export = content;
}

/** The text of any file. */
declare module '*?raw' {
  const text: string;
  export default text;
}
