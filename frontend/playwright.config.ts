import { defineConfig, devices } from '@playwright/test'

/** Runs the core journeys against the Docker demo, which must already be running. See README.md. */
export default defineConfig({
  testDir: './e2e',
  testMatch: '*.e2e.ts',
  // A test that only passes the second time has a problem worth seeing.
  retries: 0,
  // The demo is one small computer, and the tests share its login limits.
  workers: 1,
  forbidOnly: !!process.env.CI,
  reporter: process.env.CI ? [['list'], ['html', { open: 'never' }]] : 'list',
  use: {
    ...devices['Desktop Chrome'],
    baseURL: process.env.E2E_URL ?? `http://127.0.0.1:${process.env.DEMO_PORT ?? 8088}`,
    trace: 'retain-on-failure',
  },
})
