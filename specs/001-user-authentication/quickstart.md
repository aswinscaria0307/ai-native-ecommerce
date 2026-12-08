# Quickstart & Validation Guide: User Authentication

**Feature**: `001-user-authentication` | **Plan**: [plan.md](./plan.md) |
**Contract**: [contracts/auth-api.yaml](./contracts/auth-api.yaml) |
**Data model**: [data-model.md](./data-model.md)

This guide shows how to check that the feature works once it is implemented. It is not an
implementation guide. The commands assume the project layout in [plan.md](./plan.md).

## Prerequisites

| Tool | Version | Used for |
|---|---|---|
| JDK | 21 | Backend build and tests |
| Maven | 3.9+ (or the `./mvnw` wrapper) | Backend build |
| Docker | Running locally | Testcontainers (PostgreSQL) and the local database |
| Node.js | 20 LTS+ | Frontend |
| PostgreSQL | 16 (through Docker) | Local run only. Tests start their own database. |

## Configuration (environment variables only, no secrets in source)

| Variable | Example | Notes |
|---|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5432/ecommerce` | |
| `DB_USERNAME` / `DB_PASSWORD` | *(local values)* | Never committed (constitution §VII) |
| `AUTH_SESSION_TTL` | `PT8H` | Token lifetime ([R2](./research.md)) |
| `AUTH_RATE_LIMIT_MAX_FAILURES_PER_EMAIL_IP` | `5` | FR-006 |
| `AUTH_RATE_LIMIT_MAX_FAILURES_PER_IP` | `5` | FR-006 |
| `AUTH_RATE_LIMIT_WINDOW` | `PT15M` | FR-006 |
| `AUTH_RATE_LIMIT_RETENTION` | `PT24H` | NFR-003 retention |
| `AUTH_TRUSTED_PROXIES` | *(empty)*; for local runs where Next.js calls the backend: `127.0.0.1/32,::1/128` | CIDR list; `X-Forwarded-For` is ignored from any other source ([R8](./research.md)) |
| `BACKEND_API_URL` (frontend) | `http://localhost:8080/api/v1` | Read only on the server side by Next.js Route Handlers |
| `APP_ORIGIN` (frontend) | `http://localhost:3000` | Exact origin required by the CSRF Origin check ([R3](./research.md)) |

## 1. Automated validation (primary)

```bash
# Backend: unit, integration (Testcontainers), and architecture tests
cd backend && ./mvnw verify

# Frontend: type check, lint, unit tests
cd frontend && npm ci && npm run typecheck && npm run lint && npm test

# End-to-end (needs backend and frontend running, see section 2)
cd frontend && npx playwright test e2e/auth.spec.ts
```

**CI**: `.github/workflows/ci.yml` (task T006) runs the backend and frontend checks on every
push and pull request.

> **Manual steps** (GitHub settings; they can't be done from the repository files):
> 1. **Branch protection**: the workflow alone doesn't block merges. Enable branch
>    protection on `main` (Settings → Branches) and mark the CI checks as **required**, as
>    constitution §VIII requires ("Branch protection on `main` requires mandatory CI checks
>    to pass").
> 2. **Secret scanning**: enable GitHub **secret scanning** and **push protection**
>    (Settings → Code security). Constitution §VII requires "Secret scanning finds no
>    credentials in the repository".

**Expected**: every command exits with status 0. `mvnw verify` applies the Flyway migrations
to a throwaway PostgreSQL container, which also checks the migrations.

## 2. Local run

```bash
docker run -d --name ecommerce-db -p 5432:5432 \
  -e POSTGRES_DB=ecommerce -e POSTGRES_USER=$DB_USERNAME -e POSTGRES_PASSWORD=$DB_PASSWORD \
  postgres:16

cd backend && ./mvnw spring-boot:run       # Flyway migrates on startup
cd frontend && npm run dev                 # http://localhost:3000
```

OpenAPI document: `http://localhost:8080/v3/api-docs`. Swagger UI:
`http://localhost:8080/swagger-ui.html`. Check that both endpoints match
[contracts/auth-api.yaml](./contracts/auth-api.yaml).

**Test accounts**: registration is out of scope, and no seed data ships with the
migrations. To check things by hand, insert a `users` row with a BCrypt (cost 12) hash
generated locally. The column rules are in [data-model.md](./data-model.md#1-users). Use
one `CUSTOMER`, one `ADMIN`, and one `DISABLED` account.

**End-to-end test** (`frontend/e2e/auth.spec.ts`): it seeds and deletes its own `CUSTOMER`
account with direct SQL, through `docker exec <container> psql` (`frontend/e2e/support/database.ts`).
Run the backend with `AUTH_TRUSTED_PROXIES=127.0.0.1/32,::1/128` and the frontend with
`APP_ORIGIN` and `BACKEND_API_URL` set, then:

```bash
cd frontend
DB_USERNAME=<db user> APP_ORIGIN=http://localhost:3000 \
  BACKEND_API_URL=http://localhost:8080/api/v1 npx playwright test e2e/auth.spec.ts
# Optional: E2E_DB_CONTAINER (default ecommerce-db), E2E_DB_NAME (default ecommerce)
```

## 3. Acceptance scenarios

Each row maps to a spec acceptance criterion (§6). Each one is covered by an automated test,
listed under "Test level".

| # | Scenario | Request | Expected | Test level |
|---|---|---|---|---|
| A1 | Valid login (customer) | `POST /auth/login` with valid credentials | `200`; body has `token`, `tokenType=Bearer`, `expiresAt`, `role=CUSTOMER`; `Cache-Control: no-store` | Integration, E2E |
| A2 | Valid login (admin) | Same, admin account | `200`, `role=ADMIN` | Integration |
| A3 | Email case and space insensitivity | Email `" Jane@Shop.com "` for account `jane@shop.com` | `200` | Unit (normalizer), Integration |
| A4 | Wrong password | Valid email, wrong password | `401` generic body | Integration |
| A5 | Unknown email | Unregistered email | `401`, **byte-identical** to A4 | Integration |
| A6 | Disabled account, correct password | Disabled account | `401`, byte-identical to A4 | Integration |
| A7 | Disabled account, wrong password | Disabled account | `401`, byte-identical to A4 | Integration |
| A7a | All-whitespace password | Valid email, password `"   "` | `401`, byte-identical to A4 (not `400`); counted as a failure | Unit, Integration |
| A8 | Timing protection | Every failure path (unknown email, wrong password, disabled, all-whitespace or over-length password) | The password encoder is called exactly once on each path (a dummy hash for an unknown email); the `401` bodies are identical | Unit, Integration |
| A9 | Email + IP rate limit | 5 failures for one email (mixed case forms) from IP X, then a 6th attempt from X with the **correct** password | 6th attempt → `429`; account `status` unchanged | Integration |
| A10 | Per-IP rate limit | 5 failures for different emails from one IP, then a 6th | `429` | Integration |
| A11 | Rate limit doesn't reveal registration | Exhaust the limit for a registered and an unregistered email | `429` bodies identical; `login_attempts` rows recorded the same way for both | Integration |
| A12 | Disabled attempts count | 5 correct-password attempts on a disabled account, then a 6th | 6th → `429` | Integration |
| A13 | Window expiry | 5 failures, then move the injected `Clock` forward 15 min | Next attempt is checked normally (not `429`) | Integration |
| A13a | No targeted lockout | 5 failures for email E from IP X, then a correct login for E from IP Y | `200` from Y; X is still blocked | Integration |
| A13b | Success resets only the pair | 4 failures for E from X → success for E from X | All of that pair's rows have `pair_reset_at` set; the per-IP count for X is still 4, so 1 more failure from X with any email blocks X | Integration, Unit |
| A13c | Trusted proxy | `X-Forwarded-For: 203.0.113.9` from an untrusted remote address, then from a trusted one | Untrusted: the failure is recorded under the remote address. Trusted: recorded under `203.0.113.9`. A forged left-most entry before a trusted chain is ignored. | Unit (`ClientIpResolver`), Integration |
| A13d | Retention | Rows dated 24 h + 1 min and 23 h old, then the cleanup task runs | Only the older row is deleted | Integration |
| A14 | Logout | `POST /auth/logout` with token T1 | `204`; reusing T1 on logout → `401` | Integration, E2E |
| A15 | Other sessions survive | Log in twice (T1, T2), log out T1 | T2 still accepted | Integration |
| A16 | Missing or invalid token | Logout without a token, with garbage, or with an expired token | `401` with `WWW-Authenticate: Bearer` | Integration |
| A17 | Validation | Missing email, malformed email, empty password | `400` Problem Details with `errors[]`; **not** counted as a failure | Integration |
| A18 | Token of a disabled account | Log in (T1), set the account to `DISABLED`, then call logout with T1 | `401`, with no change to the session row needed | Integration |
| A19 | Token expiry | Log in, then move the injected `Clock` forward 8 h | The token is rejected with `401` | Integration |
| A20 | Role from token | Log in as a customer and as an admin, then resolve each token through the auth service's session lookup | The `AuthenticatedUser.role` is `CUSTOMER` and `ADMIN` respectively | Integration |
| A21 | Frontend cookie | Log in through `/api/auth/login` | `Set-Cookie: __Host-session=…; HttpOnly; Secure; SameSite=Strict; Path=/` | Frontend unit, E2E |
| A22 | CSRF Origin check | `POST /api/auth/login` or `/api/auth/logout` with a foreign or missing `Origin`/`Referer` | `403`; the backend is not called | Frontend unit |
| A23 | CSRF content type | The same routes with a form-encoded body | `415`; the backend is not called | Frontend unit |

## 4. Non-functional checks

- **No plaintext tokens**: the `auth_sessions` table holds no raw token, only a
  64-character hex hash (integration test). Password-hash storage (NFR-001) is verified by
  feature 002 (User Registration), because this feature never writes password hashes.
- **Logs**: run A1, A4, A5 and A14, then search the captured logs for the password and the
  token. There should be no matches (an integration test with a log capture appender).
- **Architecture**: ArchUnit tests pass. Controllers depend only on an allow-list: their own
  module's `api` (including DTOs) and `application` packages, `auth.security`, `common`,
  `java..`, `javax..`, `jakarta..`, `org.springframework..` and
  `io.swagger.v3.oas.annotations..` (plan.md → Testing Approach). No class outside `auth`
  imports `auth`'s repositories or entities.
- **HTTPS (NFR-002)**: **deferred verification**. It's set up at deployment and can't be
  checked locally; see plan.md → *Deferred Verification*.
