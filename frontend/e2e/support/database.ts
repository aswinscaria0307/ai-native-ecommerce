// Test accounts for the end-to-end tests, inserted with direct SQL (quickstart.md → Test accounts;
// tasks.md T058). Registration is out of scope and the migrations ship no seed rows.
//
// SQL runs through `psql` inside the local PostgreSQL container from quickstart.md → Local run,
// so no database driver is added to the frontend.
//   E2E_DB_CONTAINER  container name   (default: ecommerce-db)
//   E2E_DB_NAME       database name    (default: ecommerce)
//   DB_USERNAME       database user    (required, as for the backend)
import { execFileSync } from "node:child_process";

/** A password used only by these tests. It is not a secret. */
export const TEST_PASSWORD = "e2e-Passw0rd!";

/** BCrypt (cost 12) hash of TEST_PASSWORD, generated locally with `htpasswd -bnBC 12`. */
const TEST_PASSWORD_HASH = "$2y$12$0bZ0H/zilTNwrFn19F9rIugbemrZHcZAcq3NTBLDpKPP3YZuN4Hf2";

function psql(sql: string): string {
  const user = process.env.DB_USERNAME;
  if (!user) {
    throw new Error("DB_USERNAME must be set to seed end-to-end test accounts.");
  }
  return execFileSync(
    "docker",
    [
      "exec",
      "-i",
      process.env.E2E_DB_CONTAINER ?? "ecommerce-db",
      "psql",
      "-U",
      user,
      "-d",
      process.env.E2E_DB_NAME ?? "ecommerce",
      "-v",
      "ON_ERROR_STOP=1",
      "-qtA",
    ],
    { input: sql, encoding: "utf8" },
  ).trim();
}

/** A unique, already normalized email (research.md R5), safe to embed in SQL. */
export function uniqueEmail(): string {
  return `e2e-${Date.now()}-${Math.floor(Math.random() * 1e6)}@shop.test`;
}

export function createActiveCustomer(email: string): void {
  if (!/^[a-z0-9.@-]+$/.test(email)) {
    throw new Error(`Unexpected characters in test email ${email}`);
  }
  psql(
    `INSERT INTO users (email, password_hash, role, status) VALUES ('${email}', '${TEST_PASSWORD_HASH}', 'CUSTOMER', 'ACTIVE');`,
  );
}

export function deleteAccount(email: string): void {
  if (!/^[a-z0-9.@-]+$/.test(email)) {
    throw new Error(`Unexpected characters in test email ${email}`);
  }
  psql(
    `DELETE FROM auth_sessions WHERE user_id IN (SELECT id FROM users WHERE email = '${email}');
     DELETE FROM login_attempts WHERE email = '${email}';
     DELETE FROM users WHERE email = '${email}';`,
  );
}
