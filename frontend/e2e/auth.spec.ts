// Critical journey: browser login and logout (spec US4; quickstart.md A21; tasks.md T058).
//
// Needs the backend, the frontend and the local database running (quickstart.md → Local run):
//   APP_ORIGIN       frontend origin   (default: http://localhost:3000)
//   BACKEND_API_URL  backend API       (default: http://localhost:8080/api/v1)
//   DB_USERNAME, E2E_DB_CONTAINER, E2E_DB_NAME: see e2e/support/database.ts
import { expect, test } from "@playwright/test";
import { createActiveCustomer, deleteAccount, TEST_PASSWORD, uniqueEmail } from "./support/database";

const BACKEND_API_URL = (process.env.BACKEND_API_URL ?? "http://localhost:8080/api/v1").replace(/\/+$/, "");
const SESSION_COOKIE = "__Host-session";

const email = uniqueEmail();

test.beforeAll(() => {
  createActiveCustomer(email);
});

test.afterAll(() => {
  deleteAccount(email);
});

test("log in through /login, see the session state, log out, and the old token is revoked", async ({
  page,
  context,
  request,
}) => {
  await page.goto("/login");
  await page.getByLabel("Email").fill(email);
  await page.getByLabel("Password").fill(TEST_PASSWORD);
  await page.getByRole("button", { name: "Log in" }).click();

  // Logged in: the home page shows the "session cookie present" state.
  await expect(page).toHaveURL("/");
  await expect(page.getByText("Session cookie present")).toBeVisible();

  // A21: the cookie carries every required attribute and is not readable by scripts.
  const session = (await context.cookies()).find((cookie) => cookie.name === SESSION_COOKIE);
  expect(session).toBeDefined();
  expect(session).toMatchObject({ httpOnly: true, secure: true, sameSite: "Strict", path: "/" });
  expect(session!.expires).toBeGreaterThan(Date.now() / 1000);
  expect(await page.evaluate(() => document.cookie)).not.toContain(SESSION_COOKIE);
  const oldToken = session!.value;

  // Log out: the cookie is gone and the page shows the logged-out state.
  await page.getByRole("button", { name: "Log out" }).click();
  await expect(page.getByText("No session cookie")).toBeVisible();
  expect((await context.cookies()).map((cookie) => cookie.name)).not.toContain(SESSION_COOKIE);

  // The captured old token was revoked in the backend.
  const response = await request.post(`${BACKEND_API_URL}/auth/logout`, {
    headers: { Authorization: `Bearer ${oldToken}` },
  });
  expect(response.status()).toBe(401);
});

test("a wrong password shows the generic message and sets no cookie", async ({ page, context }) => {
  await page.goto("/login");
  await page.getByLabel("Email").fill(email);
  await page.getByLabel("Password").fill("not-the-password");
  await page.getByRole("button", { name: "Log in" }).click();

  // Scoped to the form: Next.js adds its own route announcer with role="alert".
  await expect(page.locator("form").getByRole("alert")).toHaveText("Invalid email or password.");
  await expect(page).toHaveURL("/login");
  expect((await context.cookies()).map((cookie) => cookie.name)).not.toContain(SESSION_COOKIE);
});
