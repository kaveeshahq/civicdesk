import { defineConfig, devices } from "@playwright/test";

/**
 * Browser tests of the main flows, run against a real stack: database, backend and this
 * app, all started beforehand (see README.md). Nothing is mocked.
 *
 *   E2E_BASE_URL                  where this app listens (default http://localhost:3000)
 *   E2E_PLATFORM_ADMIN_EMAIL      the backend's bootstrap Platform Administrator
 *   E2E_PLATFORM_ADMIN_PASSWORD
 *   E2E_BROWSER_CHANNEL           "chrome" or "msedge" to use an installed browser instead
 *                                 of the one Playwright downloads
 */
const channel = process.env.E2E_BROWSER_CHANNEL || undefined;

export default defineConfig({
  testDir: "./e2e",
  outputDir: "./test-results",
  globalSetup: "./e2e/global-setup.ts",
  // The tests share one seeded institution and the backend's sign-in limits, so they run in order.
  fullyParallel: false,
  workers: 1,
  forbidOnly: Boolean(process.env.CI),
  retries: 0,
  // Generous on purpose. The whole stack runs on one laptop next to the browser, and when
  // memory is short any of them can freeze for some seconds. A test that passes is not
  // slowed down by this; only waiting for something that never comes takes longer.
  timeout: 120_000,
  expect: { timeout: 25_000 },
  reporter: [["list"], ["html", { open: "never", outputFolder: "playwright-report" }]],
  use: {
    baseURL: process.env.E2E_BASE_URL ?? "http://localhost:3000",
    trace: "retain-on-failure",
    screenshot: "only-on-failure",
    locale: "en-GB",
    timezoneId: "Asia/Colombo",
  },
  projects: [
    {
      name: "desktop",
      testIgnore: /mobile\.spec\.ts/,
      use: { ...devices["Desktop Chrome"], channel, viewport: { width: 1366, height: 800 } },
    },
    {
      name: "mobile",
      testMatch: /mobile\.spec\.ts/,
      use: { ...devices["Pixel 7"], channel },
    },
  ],
});
