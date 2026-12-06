import { defineConfig, devices } from "@playwright/test";

// End-to-end tests run against an already running frontend and backend
// (specs/001-user-authentication/quickstart.md → Local run).
const baseURL = process.env.APP_ORIGIN ?? "http://localhost:3000";

export default defineConfig({
  testDir: "./e2e",
  fullyParallel: false,
  forbidOnly: !!process.env.CI,
  retries: process.env.CI ? 1 : 0,
  reporter: "list",
  use: {
    baseURL,
    trace: "on-first-retry",
  },
  projects: [{ name: "chromium", use: { ...devices["Desktop Chrome"] } }],
});
