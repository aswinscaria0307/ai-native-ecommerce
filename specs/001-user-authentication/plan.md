# Implementation Plan: User Authentication

**Branch**: `001-user-authentication` | **Date**: 2026-12-04 | **Spec**: [spec.md](./spec.md)

**Input**: Feature specification from `/specs/001-user-authentication/spec.md`

**Status**: Plan review completed on 2026-12-04. All Ask First items are approved (see
*Approval Record*).

## Summary

Registered users (customers and administrators) log in with an email and password and get a
bearer token. They can end their current session. The backend:
- normalizes emails (trim and lowercase)
- checks BCrypt password hashes (cost 12)
- issues **opaque random tokens** (ADR-002) that last 8 hours with no refresh. Only their
  SHA-256 hashes are stored, in `auth_sessions`.
- determines the user's role from a valid token through that session lookup (FR-004)
- rejects revoked tokens, expired tokens, and tokens of accounts disabled after login
  (FR-003, FR-005)

Failed logins are limited by a **PostgreSQL-backed sliding window** with two limits (FR-006):
- 5 per 15 minutes for each **email + IP** pair, reset by a successful login from that pair
- 5 per 15 minutes for each **IP**, never reset

The client IP comes from `X-Forwarded-For` only when the request arrives through a
configured trusted proxy. Failed-attempt records are deleted after 24 hours.

Every failure returns the same RFC 9457 Problem Details body. Failures run the same single
BCrypt comparison, using a dummy hash when the email is unknown, so neither the content nor
the timing of a response reveals whether an account exists or is disabled.

The Next.js frontend provides a login page and a logout action.
- Its server-side Route Handlers keep the token in a `__Host-session` cookie that is
  `HttpOnly`, `Secure` and `SameSite=Strict`.
- They protect every route that changes state with an Origin check and a JSON-only content
  type check, which together guard against CSRF.

Design details: [research.md](./research.md) · [data-model.md](./data-model.md) ·
[contracts/auth-api.yaml](./contracts/auth-api.yaml) · [quickstart.md](./quickstart.md) ·
[ADR-002](../../docs/adr/ADR-002-authentication-token-strategy.md)

## Technical Context

**Language/Version**: Java 21 (backend); TypeScript 5.x in strict mode (frontend)

**Primary Dependencies**:
- **Backend**: Spring Boot 3.x (starters `web`, `security`, `data-jpa` and `validation`),
  Flyway, PostgreSQL JDBC driver, and springdoc-openapi.
- **Frontend**: Next.js (App Router), React, Tailwind CSS, `server-only` (Approval Record #17).

**Storage**: PostgreSQL (ADR-001). Schema managed by Flyway versioned migrations, and
accessed through Spring Data JPA repositories.

**Testing**:
- Backend: JUnit 5, Mockito, Spring Boot Test (MockMvc), Testcontainers PostgreSQL,
  ArchUnit.
- Frontend: Vitest + React Testing Library, and Playwright for end-to-end tests.

**Target Platform**: Linux server (backend JVM); Node.js 20+ server (Next.js); modern
browsers (client)

**Project Type**: Web application, with a separate frontend and backend in a modular
monolith (architecture §3)

**Performance Goals**: The spec and requirements give none for authentication. None are
invented here (research R13). Login latency is dominated by BCrypt cost 12 (about 250 ms),
and every lookup uses an index.

**Constraints**:
- Responses must not reveal whether an account exists or is disabled, in content or
  timing (NFR-003).
- No plaintext passwords or tokens are stored or logged.
- Failed-attempt records are kept for at most 24 hours.
- HTTPS in production (verification deferred; see below).
- Secrets come from environment variables only.

**Scale/Scope**: No scale targets are defined (open item). The design works across several
backend instances because all shared state is in PostgreSQL. Scope: 2 backend endpoints,
3 tables, 2 Next.js Route Handlers, 2 pages (login and home) and 1 logout action.

There are no unresolved unknowns. Every decision is in [research.md](./research.md) and
marked ✅ Approved.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| # | Principle | Status | Evidence |
|---|---|---|---|
| I | Spec-driven development | ✅ Pass | `spec.md` is clarified and amended with the plan-review decisions (FR-003, FR-004, FR-006, NFR-003). This plan traces to FR-001–FR-007 and NFR-001–NFR-003. `tasks.md` is next. |
| II | Technology stack | ✅ Pass | Next.js, React, TypeScript and Tailwind; Java 21 and Spring Boot; PostgreSQL only; Git and GitHub. |
| III | Architecture | ✅ Pass | Separate `frontend/` and `backend/`. The `auth` module owns its tables. Controllers only delegate. Other modules see only `AuthenticatedUser` and the auth service interface. Boundaries are enforced by ArchUnit tests. The frontend has no database access. |
| IV | Coding standards | ✅ Pass | Controller, service and repository layers with constructor injection. Request DTOs use Bean Validation and `@Valid`. TypeScript strict mode. Lint runs in CI. |
| V | API standards | ✅ Pass | REST, `POST` for state changes, and the status codes 200, 204, 400, 401 and 429. RFC 9457 Problem Details as the shared error format, now in `docs/architecture.md` §9. springdoc generates the OpenAPI document, which is checked against `contracts/auth-api.yaml`. DTOs only, never entities. |
| VI | Database standards | ✅ Pass | Flyway migrations; foreign keys, `NOT NULL`, `CHECK` and `UNIQUE` constraints; BCrypt hashes only. Session creation and the success reset run in one transaction. Failure records use their own transaction (R7). New tables only, so no existing data is affected. Login is not a critical business operation (constitution v1.2.0 §VI), so no rollback test is required. |
| VII | Security standards | ✅ Pass | The backend returns 401 for unauthenticated requests (tested). The Next.js Route Handlers return 403 for CSRF rejections (tested). The backend has no role-restricted endpoint yet, so role-based 403 tests come with the first admin endpoint (deviation approved; Approval Record #8). Secrets come from environment variables. Tokens are stored only as hashes. Logs contain no passwords, tokens or failed emails (R14). HTTPS verification is deferred (see below). |
| VIII | Testing standards | ✅ Pass | Unit tests for every service with logic. Testcontainers integration tests for every endpoint and acceptance criterion (quickstart §3). A Playwright end-to-end test covers the login and logout journey. |
| Gov. | Ask First items | ✅ Approved | Recorded in the *Approval Record* below, in spec Clarifications → *Plan review decisions*, and in ADR-002. |

**Gate result (pre-research)**: PASS. **Gate result (post-design, after plan review)**:
PASS. No violations, so *Complexity Tracking* is empty.

## Approval Record (plan review, 2026-12-04)

| # | Item | Decision | Where recorded |
|---|---|---|---|
| 1 | Token strategy | ✅ Opaque token with hashed server-side storage. FR-004 amended to "The system shall determine the authenticated user's role from a valid token." | spec FR-004; ADR-002; R1 |
| 2 | Token lifetime | ✅ 8 hours, absolute, no refresh | spec FR-004 and Clarifications; R2 |
| 3 | Frontend token handling | ✅ `HttpOnly` cookie set by a Next.js server route. Specified as `__Host-session` with `Secure` and `SameSite=Strict`. CSRF protection uses the Origin check and JSON-only content type on every route that changes state. | R3; ADR-002 |
| 4 | Disabled users' live sessions | ✅ FR-003 amended: existing tokens are rejected once the account is disabled. Acceptance scenario A18 added. | spec FR-003 and §6; R11 |
| 5 | Shared error format | ✅ RFC 9457 Problem Details, project-wide | `docs/architecture.md` §9; R9 |
| 6 | New dependencies | ✅ springdoc-openapi, ArchUnit, Vitest + React Testing Library, Playwright | R12 |
| 7 | Rate-limit semantics | ✅ *Approved with changes*: the email limit is keyed per email + IP; a success resets the email + IP count but never the per-IP count; unknown emails are counted identically; `X-Forwarded-For` is trusted only from configured proxies; failed-attempt rows are deleted after 24 h. | spec FR-006 and NFR-003; R7; R8 |
| 8 | 403 test deviation (constitution §VII) | ✅ Approved by the project owner on 2026-12-04. The backend has no role-restricted endpoint in this feature, so there is no "unauthorized" case to return `403` for. 401 tests cover unauthenticated access, and the Next.js CSRF guard's `403` is tested in US4. Role-based `403` tests come with the first admin endpoint. | This row; Constitution Check row VII |
| 9 | Request id source | ✅ Approved 2026-12-05: the backend generates a new UUID for every request and **ignores any incoming `X-Request-Id`**, so clients can't inject values into the logs. | tasks.md T018; research.md R14 |
| 10 | Spring Boot default user | ✅ Approved 2026-12-06 (Phase 2 review): `UserDetailsServiceAutoConfiguration` is excluded through `spring.autoconfigure.exclude` in `application.yml`. Authentication uses Bearer tokens only (ADR-002), and without the exclusion Spring Boot creates an unused in-memory user and logs its generated password at startup, which constitution §VII forbids. | `backend/src/main/resources/application.yml`; tasks.md T019 |
| 11 | Controller dependency allow-list | ✅ Approved 2026-12-06 (Phase 2 review): ArchUnit checks controllers against an allow-list instead of a ban: their own module's `api` (including DTOs) and `application` packages, `auth.security`, `common`, `java..`, `javax..`, `jakarta..`, `org.springframework..`, and `io.swagger.v3.oas.annotations..` (so controllers can carry OpenAPI annotations for the contract, T026/T034). Every other dependency fails. | `ArchitectureTest`; Testing Approach row *Architecture*; tasks.md T023; quickstart.md §4 |
| 12 | No logging in controllers | ✅ Approved 2026-12-06 (Phase 2 review): `org.slf4j` is **not** on the controller allow-list. Login event logging (research.md R14) belongs in the service layer, so controllers don't log directly. | `ArchitectureTest`; research.md R14 |
| 13 | No package cycles within modules | ✅ Approved 2026-12-07 (Phase 4 review): an ArchUnit rule requires the first-level packages of each module (`<module>.api`, `.application`, `.domain`, `.infrastructure`, `.security`) to be free of cycles. All modules' packages are sliced the same way, so a cycle that crosses modules is reported too. | `ArchitectureTest.noPackageCyclesWithinModules`; Testing Approach row *Architecture* |
| 14 | Public auth types in `auth.api` | ✅ Approved 2026-12-07 (Phase 4 review): `auth.api` holds the auth module's public contract: `Role`, `AuthenticatedUser` (moved from `auth.security`) and the `AuthenticationService` interface with `LoginResult` (moved from `auth.application`), next to the controller and DTOs. `AuthenticationServiceImpl` stays in `auth.application`. Dependencies now run one way: `application` → `api`, `domain` → `api`, `security` → `api`/`application`; `api` depends on nothing else in `auth`. | data-model.md → *Non-persistent domain types*; tasks.md T029, T035, T037; Project Structure |
| 15 | `ClientIpResolver` interface in `auth.api` | ⤴ Superseded by #16. Approved 2026-12-07 (Phase 5 implementation): T049 had `AuthController` (`auth.api`) use `ClientIpResolver`, which T046 placed in `auth.security`. Because `auth.security` already depends on `auth.api`, that made an `api` → `security` → `api` cycle, which broke #13 and #14. Following the #14 pattern, `ClientIpResolver` is now a public interface in `auth.api`, and `TrustedProxyClientIpResolver` in `auth.security` implements it. The controller depends only on `auth.api`. | tasks.md T040, T046, T049; Project Structure; `ArchitectureTest.noPackageCyclesWithinModules` |
| 16 | Client IP resolution in `common.web` | ✅ Approved 2026-12-07 (Phase 5 review): client IP resolution is application-wide, so `ClientIpResolver` (interface), `TrustedProxyClientIpResolver` and `IpLiterals` move to `common.web`. Shared code never depends on business modules (architecture §9; `ArchitectureTest`), so `TrustedProxyClientIpResolver` takes the trusted-proxy ranges as a constructor argument and reads no `auth` configuration. The auth module creates the bean from `auth.trusted-proxies` in `SecurityConfig`, as it does for `PasswordEncoder`. The property name, the `AUTH_TRUSTED_PROXIES` variable, its empty default and the resolution rules (R8) are unchanged. `AuthController` and `LoginRateLimiter` depend on `common.web`, which the controller allow-list (#11) already permits. | tasks.md T040, T046, T049; research.md R8; Project Structure |
| 17 | `server-only` dependency | ✅ Approved 2026-12-08 (Phase 6 review): `server-only` (0.0.1, pinned, a runtime dependency) is added to the approved list in #6. `frontend/src/lib/api/backendClient.ts` imports it, so the Next.js build fails if a client component imports the backend client. The ESLint `no-restricted-imports` rule for `src/components/**` stays as a second, earlier check. Vitest aliases `server-only` to the package's own no-op `empty.js`, because tests run server modules outside the React Server environment. | `frontend/package.json`; `frontend/vitest.config.ts`; `frontend/eslint.config.mjs`; tasks.md T056 |
| 18 | Route Handler behaviour (US4) | ✅ Approved 2026-12-08 (Phase 6 review): (1) a logout rejected by the CSRF guard keeps the cookie, so other sites can't log users out; (2) when the backend can't be reached, login returns `502` Problem Details with no cookie, and logout returns `502` Problem Details but still clears the cookie, leaving the server session valid until it expires; (3) if `APP_ORIGIN` isn't set, the CSRF guard throws, so state-changing requests fail closed; (4) the login Route Handler requires a JSON object with a string `email` and `password` and otherwise returns `400` Problem Details without calling the backend. | spec.md FR-005 and Clarifications (Phase 6 review); Request Flows → Frontend Route Handlers; tasks.md T057 |

## Request Flows

**Login** (`POST /api/v1/auth/login`, public):
1. The controller validates the `LoginRequest` (400 on failure; not counted). The email is trimmed **before** its format and length checks. The password is never trimmed or altered; any non-empty string passes validation, so an all-whitespace password reaches the credential check and gets the normal 401.
   `ClientIpResolver` works out the client IP using the trusted-proxy rules (R8). The
   controller passes the email, password and IP to `AuthenticationService`.
2. Normalize the email (R5).
3. **Rate-limit check**, over the last 15 minutes:
   - failures for this (email, IP) pair where `pair_reset_at IS NULL`;
   - all failures for this IP.

   If either count is 5 or more, return 429 without checking the password. Registered and
   unregistered emails are treated identically.
4. Load the user by normalized email.
5. Run exactly one BCrypt comparison: against the stored hash, or against the dummy hash
   for an unknown email or a password over 72 bytes (R4, R6). This runs **outside any
   transaction**, so no database connection is held during the ~250 ms BCrypt work
   (Phase 3 review, 2026-12-06).
6. If the password doesn't match, the user is unknown, or the status is `DISABLED`: record
   the failure (`REQUIRES_NEW`) and return the generic 401.
7. Otherwise, in **one short transaction** that contains only these writes (no BCrypt):
   - create an `auth_sessions` row with the token hash and `expires_at = now + 8 h`;
   - set `pair_reset_at = now()` on this (email, IP) pair's rows that aren't yet reset.

   Return 200 with the token, `tokenType`, `expiresAt` and `role`, plus
   `Cache-Control: no-store`.

**Authenticated request / logout** (`POST /api/v1/auth/logout`, Bearer):
1. The security filter takes the Bearer token, hashes it, and looks up the session. The
   session must be not revoked and not expired, and its user must be `ACTIVE`. If not, the
   entry point returns 401 Problem Details with `WWW-Authenticate: Bearer`.
2. The filter builds `AuthenticatedUser(userId, role, sessionId)`. This is how the role is
   determined from the token (FR-004).
3. The controller passes the `sessionId` to `AuthenticationService.logout`. The service sets
   `revoked_at = now()` on **that session only** and returns 204.

**Frontend Route Handlers** (`POST /api/auth/login`, `POST /api/auth/logout` in Next.js):
1. **CSRF guard** (shared helper, runs first):
   - `Origin`, or the origin taken from `Referer` when `Origin` is missing, must equal
     `APP_ORIGIN`. Otherwise return 403 Problem Details.
   - `Content-Type` must be `application/json`. Otherwise return 415 Problem Details.
2. Call the backend on the server side. Forward the incoming `X-Forwarded-For` header
   **unchanged** (see *Deviation: X-Forwarded-For handling* below). The Next.js server and
   the edge proxy are both listed in the backend's `AUTH_TRUSTED_PROXIES`.
3. **Login success**: set the cookie
   `__Host-session=<token>; HttpOnly; Secure; SameSite=Strict; Path=/; Max-Age=<seconds until expiresAt>`.
   Return the role and expiry to the page, **never the token**.
4. **Logout**: call the backend logout API with the cookie's token as a Bearer header, then
   clear the cookie (`Max-Age=0` with the same attributes). The cookie is cleared even if
   the backend returns 401. If the backend can't be reached, the handler returns 502
   Problem Details and still clears the cookie; the server session stays valid until it
   expires (spec FR-005; Approval Record #18).
5. Backend 401 and 429 responses are passed to the page as generic messages.
6. Every error the handlers return is RFC 9457 Problem Details
   (`src/lib/api/problemDetails.ts`), including the 400 for a login body that isn't a JSON
   object with a string `email` and `password` (the backend isn't called), the CSRF guard's
   403 and 415, and 502 when the backend can't be reached (Approval Record #18).

**Deviation: X-Forwarded-For handling** (approved in the task review, 2026-12-04; task T056).
The plan originally said the Next.js Route Handler appends the browser's IP to
`X-Forwarded-For`. It forwards the incoming header **unchanged** instead, because:
- Next.js Route Handlers have no reliable access to the TCP peer address. `request.ip` was
  removed from the App Router API, so the handler can't learn the browser's IP itself.
- The trusted edge proxy in front of Next.js already appends the browser's IP to
  `X-Forwarded-For`. When the header is forwarded unchanged, the backend's right-to-left
  walk (research.md R8) skips the Next.js server (the connection address) and the edge proxy
  (both trusted), and stops at the browser's IP.
- Appending a value Next.js can't verify would add nothing, and copying a client-supplied
  value would let users fake their IP.

**Deployment constraint**: The Next.js server must never be directly internet-facing; a
trusted edge proxy must set X-Forwarded-For. If browsers could reach Next.js directly, they
could send their own `X-Forwarded-For`, and the backend would believe it because the
request arrives from the trusted Next.js server.

**Retention** (scheduled task in the auth module, hourly): delete `login_attempts` rows with
`attempted_at < now − 24 h` (R7).

## Testing Approach

| Level | Tool | Scope |
|---|---|---|
| Unit | JUnit 5 and Mockito, with an injected `Clock` | `EmailNormalizer`; `ClientIpResolver` (untrusted source ignores `X-Forwarded-For`, right-to-left walk, forged left-most entry, invalid entries, IPv6); `AuthenticationService` (every branch, plus one `matches` call on every failure path, R6); `LoginRateLimiter` (both limits, window boundaries, which failures count, pair reset doesn't affect the per-IP count); `SessionTokenService` (token length and entropy source, hashing); expiry using a fixed `Clock`. |
| Integration | Spring Boot Test, MockMvc and **Testcontainers PostgreSQL** (a single container shared through a base class) | Every scenario A1–A20 in [quickstart.md](./quickstart.md#3-acceptance-scenarios): status codes, byte-identical 401 and 429 bodies, database state (hashes only, status unchanged after the rate limit, `pair_reset_at` set on success), the disabled-after-login rejection (A18), 8-hour expiry (A19), retention deletion (A13d), Flyway migrations on a real PostgreSQL, constraint checks, and a log-capture assertion that no secrets are logged. |
| Contract | Integration test | The generated `/v3/api-docs` includes both endpoints with the schemas and status codes in `contracts/auth-api.yaml`. |
| Architecture | ArchUnit | Controllers depend only on an **allow-list**: their own module's `api` (including DTOs) and `application` packages, `auth.security`, `common`, the Java, Jakarta and Spring framework packages (`java..`, `javax..`, `jakarta..`, `org.springframework..`), and the OpenAPI annotations (`io.swagger.v3.oas.annotations..`). Any other dependency fails the rule, including `org.slf4j` (Phase 2 review, 2026-12-06; Approval Record #11, #12). Controllers never use repositories. Repositories and entities in `auth` aren't used outside `auth`. No `common` → feature-module dependencies. **No package cycles**: each first-level package of a module (`auth.api`, `auth.application`, `auth.domain`, `auth.infrastructure`, `auth.security`, `common.*`) is a slice, and the slices must be free of cycles (Approval Record #13). |
| Frontend unit | Vitest + React Testing Library | Login form messages for 400, 401 and 429; Route Handlers set the cookie with every required attribute (A21); the CSRF guard rejects a foreign or missing Origin with 403 and a non-JSON body with 415 (A22, A23); logout clears the cookie; the token never appears in a response body sent to the browser. |
| End-to-end | Playwright | Critical journey: log in → see the logged-in state → log out → a protected request fails. |

## Deferred Verification

| Requirement | Why deferred | When / how it will be verified |
|---|---|---|
| **NFR-002 (HTTPS in production)** | TLS termination belongs to the deployment architecture, which is still undecided (architecture §14). It can't be verified in local or CI test environments. | Add to the deployment checklist. When the deployment ADR is written: check that HTTP is redirected or refused, that HSTS is set, and that the `__Host-session` cookie is sent only over HTTPS. Report it as **not executed** in every completion report until then. |
| `__Host-session` cookie over HTTPS (part of NFR-002) | The cookie is `Secure`, so browsers send it only over HTTPS. Local and CI runs use `http://localhost`, which browsers treat as secure, so the HTTPS behaviour is never exercised. | Deployment checklist (T062): the site is served over HTTPS, the cookie arrives with `Secure`, and it is never sent over plain HTTP (Phase 6 review, 2026-12-08). |
| `APP_ORIGIN` per environment | The CSRF guard compares `Origin` exactly against `APP_ORIGIN`; the value depends on the deployed domain. If it is unset, state-changing requests fail closed (Approval Record #18). | Deployment checklist (T062): `APP_ORIGIN` is set to the exact public HTTPS origin (scheme, host and port, no trailing slash) in every environment (Phase 6 review, 2026-12-08). |
| Trusted-proxy configuration in real environments | `AUTH_TRUSTED_PROXIES` values depend on the deployment topology (the Next.js server and the edge proxy). | The resolver logic is unit- and integration-tested now. At deployment, check the per-environment values, and check that the Next.js server is not directly internet-facing and is reached only through the trusted edge proxy that sets `X-Forwarded-For`. |

## Open Issues (recorded at the reviewer's direction; not blocking)

1. **Rate-limit thresholds overlap** (R7): with both limits at 5 per 15 minutes, the
   per-IP limit always triggers no later than the email + IP limit. The email + IP limit
   therefore never fires on its own, and the success reset has no visible effect for a
   user on a single IP. Users behind shared NAT also share the per-IP budget. The two
   limits are configured separately, so tuning needs only a spec amendment to FR-006 and a
   configuration change.
2. **Distributed guessing**: keying the email limit by IP means guesses against one
   account spread across many IPs aren't limited per account. This is mitigated by BCrypt
   cost and the per-IP limit. MFA is out of scope.
3. **Scheduled retention task**: it uses Spring `@Scheduled`, not a job framework. It must
   be revisited when the "background job processing" decision (architecture §14) is made.
4. No performance or scale targets for authentication (R13).
5. Cleanup of expired and revoked `auth_sessions` rows isn't defined (ADR-002
   consequences).

## Project Structure

### Documentation (this feature)

```text
specs/001-user-authentication/
├── spec.md              # Approved, clarified specification (amended in plan review)
├── plan.md              # This file
├── research.md          # Phase 0: decisions R1–R14
├── data-model.md        # Phase 1: users, auth_sessions, login_attempts
├── quickstart.md        # Phase 1: validation guide, acceptance scenarios
├── contracts/
│   └── auth-api.yaml    # Phase 1: OpenAPI 3.1 contract for login and logout
└── tasks.md             # Phase 2 (/speckit-tasks; not created here)

docs/adr/ADR-002-authentication-token-strategy.md   # Token strategy decision
```

### Source Code (repository root)

The repository has no application code yet. This feature creates the initial structure.

```text
backend/
├── pom.xml
├── src/main/java/com/ainative/ecommerce/
│   ├── EcommerceApplication.java
│   ├── common/
│   │   ├── error/                 # ApiException base type + RFC 9457 GlobalExceptionHandler
│   │   ├── config/                # Clock bean; OpenApiConfig (shared ProblemDetail and
│   │   │                          # ValidationProblemDetail schemas for the OpenAPI document)
│   │   └── web/                   # RequestIdFilter (MDC requestId + X-Request-Id header);
│   │                              # ClientIpResolver (interface), TrustedProxyClientIpResolver,
│   │                              # IpLiterals (IP literal parsing, no DNS) (Approval Record #16)
│   └── auth/                      # Authentication module
│       ├── api/                   # AuthController; LoginRequest/LoginResponse DTOs; Role (public);
│       │                          # AuthOpenApiConfig (aligns generated LoginRequest schema with the contract);
│       │                          # AuthenticatedUser principal (public); AuthenticationService
│       │                          # (public interface, with LoginResult)
│       ├── application/           # AuthenticationServiceImpl,
│       │                          # LoginRateLimiter, SessionTokenService, EmailNormalizer,
│       │                          # LoginAttemptRetentionTask (@Scheduled) + AuthSchedulingConfig,
│       │                          # TooManyAttemptsException
│       ├── domain/                # User, AuthSession, LoginAttempt entities (public); AccountStatus
│       ├── infrastructure/        # Spring Data JPA repositories
│       └── security/              # SecurityConfig, BearerTokenAuthenticationFilter,
│                                  # ClientIpResolver bean from auth.trusted-proxies,
│                                  # ProblemDetail entry point
├── src/main/resources/
│   ├── application.yml            # References env vars only
│   └── db/migration/              # V1__create_users.sql, V2__create_auth_sessions.sql,
│                                  # V3__create_login_attempts.sql
└── src/test/java/com/ainative/ecommerce/
    ├── auth/unit/
    ├── auth/integration/          # Testcontainers-based API + persistence tests
    ├── support/                   # Shared PostgreSQL Testcontainer base class, fixtures
    └── architecture/              # ArchUnit rules

frontend/
├── package.json
├── src/app/
│   ├── page.tsx                   # Home: "session cookie present" state + LogoutButton
│   ├── login/page.tsx             # Login page
│   └── api/auth/
│       ├── login/route.ts         # Server-side: CSRF guard, calls backend, sets __Host-session
│       └── logout/route.ts        # Server-side: CSRF guard, calls backend, clears cookie
├── src/components/auth/           # LoginForm, LogoutButton (reusable)
├── src/lib/api/                   # backendClient.ts: server-only backend API client (imports
│                                  # server-only; forwards X-Forwarded-For unchanged);
│                                  # problemDetails.ts: RFC 9457 helper for Route Handler errors
├── src/lib/security/              # CSRF guard (Origin + content-type), session cookie helpers
└── tests/ , e2e/                  # Vitest unit tests, Playwright e2e
```

**Structure Decision**: The repository has a separate `backend/` (Spring Boot modular
monolith) and `frontend/` (Next.js), as in architecture §1 and §3.

Inside the backend, each business module is a top-level package (`auth` now; `product`,
`cart` and so on later), split into `api`, `application`, `domain`, `infrastructure` and
`security` layers. Cross-cutting code lives in `common`.

The base package `com.ainative.ecommerce` and the Maven build are proposals (R12). A reviewer
can change them without affecting the design.

## Complexity Tracking

No constitution violations. Nothing to justify.
