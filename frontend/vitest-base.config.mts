import { defineConfig } from 'vitest/config';

// Frontend 3.0 (03.4): the default pool forks one jsdom worker per CPU core. Each fork loads Angular and
// the compiled specs, and on machines with little free memory the full suite crashed with
// "Zone Allocation failed". Two workers keep the peak bounded at a small cost in wall time.
export default defineConfig({
  test: {
    maxWorkers: 2,
  },
});
