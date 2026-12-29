import { defineConfig } from 'vitest/config';

/** Replaces style sheets with empty ones: the tests do not need them. */
const noStyles = {
  name: 'no-styles',
  enforce: 'pre',
  resolveId: (id) => (id.endsWith('.scss') ? '\0no-styles' : null),
  load: (id) => (id === '\0no-styles' ? 'export default {}' : null),
};

export default defineConfig({
  plugins: [noStyles],
  test: {
    environment: 'jsdom',
    include: ['test/**/*.test.{ts,tsx}'],
    testTimeout: 30000,
    setupFiles: ['test/setup.ts'],
  },
});
