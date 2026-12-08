---

description: "Task list for 001-user-authentication"
---

# Tasks: User Authentication

**Input**: Design documents from `/specs/001-user-authentication/`

**Prerequisites**: plan.md, spec.md, research.md, data-model.md, contracts/auth-api.yaml,
quickstart.md, `docs/adr/ADR-002-authentication-token-strategy.md`

**Tests**: Included. The constitution (§VIII) requires unit tests for business logic,
integration tests for every endpoint, and end-to-end tests for critical journeys. plan.md →
*Testing Approach* defines the levels. Within each story, write the tests first and confirm
they **fail** before implementing.

**Organization**: Tasks are grouped by the user stories in spec.md → *User Stories*. Those
stories group the functional requirements; they add no new requirements:

| Story | Title | Priority | Requirements covered |
|---|---|---|---|
| US1 | Log in with email and password | P1 🎯 MVP | FR-001, FR-002, FR-003 (login), FR-004 (token issue, lifetime), FR-007, NFR-001, NFR-003 (errors, timing) |
| US2 | Use a token, and log out | P1 | FR-003 (existing tokens), FR-004 (role from token, expiry), FR-005 |
| US3 | Login rate limiting | P2 | FR-006, NFR-003 (identical limiting, 24 h retention) |
| US4 | Browser login and logout (Next.js) | P3 | FR-001 and FR-005 through the UI; R3 cookie and CSRF protection |

**Execution mode**: Sequential, **one phase at a time**, in this order: Setup →
Foundational → US1 → US2 → US3 → US4 → Polish (task review, 2026-12-04). Within a phase,
tasks run in ID order. `[P]` markers are kept only to show which tasks are independent;
they aren't run in parallel.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Independent of the other tasks in its phase (different files, no dependencies on incomplete tasks). Informational only; execution is sequential
- **[Story]**: Which user story this task belongs to (US1–US4)

## Path Conventions

- All paths are relative to the repository root.
- Backend Java base package directory: `backend/src/main/java/com/ainative/ecommerce/`.
  Tests: `backend/src/test/java/com/ainative/ecommerce/`.
- Frontend: `frontend/src/`, unit tests in `frontend/tests/`, end-to-end tests in
  `frontend/e2e/`.
- Field constraints are canonical in `data-model.md`. Tasks cite them as
  `data-model.md` → `table.column` or `Type.field` instead of repeating them.

---

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Project initialization and basic structure (plan.md → *Project Structure*;
research.md R12)

- [X] T001 Create the backend Maven project in `backend/pom.xml` with the Maven wrapper (`backend/mvnw`, `backend/.mvn/wrapper/`). Use the Spring Boot 3.x parent and Java 21.
  - Dependencies: `spring-boot-starter-web`, `-security`, `-data-jpa`, `-validation`, `flyway-core`, `flyway-database-postgresql`, `postgresql`, `springdoc-openapi-starter-webmvc-ui`.
  - Test dependencies: `spring-boot-starter-test`, `spring-security-test`, `spring-boot-testcontainers`, `org.testcontainers:postgresql`, `org.testcontainers:junit-jupiter`, `com.tngtech.archunit:archunit-junit5`.
  - Configure `maven-compiler-plugin` with `-Xlint:all -Werror` as the backend lint check.
  - Declare `maven-failsafe-plugin` (version and executions from the Spring Boot parent), so `./mvnw verify` runs the `*IT` integration tests. Without it, Surefire skips them (Phase 2 decision, 2026-12-06).
  - Add no other plugins or dependencies.
- [X] T002 Create the Spring Boot entry point in `backend/src/main/java/com/ainative/ecommerce/EcommerceApplication.java`.
- [X] T003 [P] Create `backend/src/main/resources/application.yml`. It must reference environment variables only, with no secret values.
  - Datasource from `DB_URL`, `DB_USERNAME` and `DB_PASSWORD`. Flyway enabled.
  - `spring.jpa.hibernate.ddl-auto=validate` and `spring.jpa.open-in-view=false`.
  - `spring.mvc.problemdetails.enabled=true` and `server.forward-headers-strategy=none`.
  - Bind the `auth.*` properties to the environment variables listed in quickstart.md → *Configuration*:
    - `auth.session.ttl` (default `PT8H`) and `auth.password.bcrypt-strength` (default 12);
    - `auth.rate-limit.max-failures-per-email-ip`, `auth.rate-limit.max-failures-per-ip`, `auth.rate-limit.window`, `auth.rate-limit.retention`, `auth.rate-limit.cleanup-interval`;
    - `auth.trusted-proxies` (default empty).
- [X] T004 [P] Initialize the Next.js App Router project in `frontend/package.json` with TypeScript (`strict: true` in `frontend/tsconfig.json`), Tailwind CSS and ESLint.
  - Scripts: `typecheck` (`next typegen && tsc --noEmit`, so the generated route types exist before type checking), `lint`, `test` (Vitest) and `e2e` (Playwright).
    - `test` runs `vitest run --passWithNoTests` until the first frontend tests exist. This flag is temporary: T051 removes it (Phase 1 review, 2026-12-06).
  - devDependencies: `vitest`, `@testing-library/react`, `@testing-library/jest-dom`, `jsdom`, `@playwright/test`, and `@testing-library/dom` (a required peer dependency of `@testing-library/react`).
  - Tooling devDependencies implied by the approved TypeScript, Tailwind CSS and ESLint choices: `typescript`, `@types/node`, `@types/react`, `@types/react-dom`, `tailwindcss`, `@tailwindcss/postcss`, `eslint`, `eslint-config-next`.
  - No other dependencies. Commit `frontend/package-lock.json` so that `npm ci` installs the exact locked versions.
- [X] T005 [P] Create `frontend/vitest.config.ts` (jsdom environment, `tests/` directory) and `frontend/playwright.config.ts` (`e2e/` directory, `baseURL` from `APP_ORIGIN`).
- [X] T006 [P] Create the CI workflow `.github/workflows/ci.yml`. It runs `./mvnw verify` in `backend/`, and `npm ci`, `npm run typecheck`, `npm run lint` and `npm test` in `frontend/`. These are the mandatory checks in constitution §VIII; Docker is available for Testcontainers.

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Schema, entities, shared security and error infrastructure, and test support
that every story needs.

**⚠️ CRITICAL**: No user story work can begin until this phase is complete.

- [X] T007 Create the Flyway migration `backend/src/main/resources/db/migration/V1__create_users.sql` for these columns, with their constraints and defaults from data-model.md: `users.id`, `users.email`, `users.password_hash`, `users.role`, `users.status`, `users.created_at`, `users.updated_at`. Add no seed rows (data-model.md → *Creating accounts*).
- [X] T008 Create the Flyway migration `backend/src/main/resources/db/migration/V2__create_auth_sessions.sql` for these columns, with their constraints and indexes from data-model.md: `auth_sessions.id`, `auth_sessions.user_id`, `auth_sessions.token_hash`, `auth_sessions.created_at`, `auth_sessions.expires_at`, `auth_sessions.revoked_at`.
- [X] T009 [P] Create the enum `Role` in `backend/src/main/java/com/ainative/ecommerce/auth/api/Role.java`, in the public `auth.api` package, so `AuthenticatedUser` can expose it without other modules touching `auth.domain`. Create the enum `AccountStatus` in `.../auth/domain/AccountStatus.java`. Their values must match the `CHECK` values of `users.role` and `users.status` in data-model.md.
- [X] T010 [P] Create the JPA entity `User` in `backend/src/main/java/com/ainative/ecommerce/auth/domain/User.java`, mapping `users.*` from data-model.md. Store `users.role` and `users.status` as strings (`@Enumerated(STRING)`). Make the entity `public`, so `auth.infrastructure` and `auth.application` can use it. It never appears in DTOs or outside the `auth` module; the ArchUnit rules (T023) enforce that boundary.
- [X] T011 [P] Create the JPA entity `AuthSession` in `backend/src/main/java/com/ainative/ecommerce/auth/domain/AuthSession.java`, mapping `auth_sessions.*` from data-model.md, with a many-to-one relation to `User`. Make it `public`; the module boundary is enforced by T023.
- [X] T012 Create the Spring Data repositories `UserRepository` (`findByEmail`) and `AuthSessionRepository` in `backend/src/main/java/com/ainative/ecommerce/auth/infrastructure/` (depends on T010, T011).
- [X] T013 [P] Create `AuthProperties` (`@ConfigurationProperties("auth")`, validated) in `backend/src/main/java/com/ainative/ecommerce/auth/application/AuthProperties.java`. It holds every `auth.*` property listed in T003.
- [X] T014 [P] Create a `Clock` bean (UTC system clock) in `backend/src/main/java/com/ainative/ecommerce/common/config/TimeConfig.java`. All time-dependent auth code must use the injected `Clock` (plan.md → *Testing Approach*).
- [X] T015 [P] Implement `EmailNormalizer` (trim, then `toLowerCase(Locale.ROOT)`; research.md R5) in `backend/src/main/java/com/ainative/ecommerce/auth/application/EmailNormalizer.java`. Its output is the stored form of `users.email` in data-model.md.
- [X] T016 [P] Implement `SessionTokenService` (research.md R1; ADR-002) in `backend/src/main/java/com/ainative/ecommerce/auth/application/SessionTokenService.java`. It generates 32 `SecureRandom` bytes, encoded as base64url with no padding. It computes the lowercase hex SHA-256 hash stored in `auth_sessions.token_hash` (data-model.md).
- [X] T017 Implement the shared RFC 9457 error handling (research.md R9) in `backend/src/main/java/com/ainative/ecommerce/common/error/ApiException.java` and `backend/src/main/java/com/ainative/ecommerce/common/error/GlobalExceptionHandler.java`.
  - `ApiException`: an abstract `RuntimeException` base type that carries an HTTP status, a title and a detail. Feature modules signal API errors by extending it.
  - Use `@RestControllerAdvice` with `ProblemDetail`. An `ApiException` handler builds the Problem Details response from the exception's status, title and detail.
  - The handler **never references feature-module classes**. Feature exceptions reach it only through `ApiException`, so T023's rule "`common` doesn't depend on feature modules" holds.
  - Bean Validation and malformed-body errors return `400` with an `errors[]` array of `{field, message}` entries (contract `ValidationProblemDetail`).
  - Unexpected errors return `500` with no internal details (requirements NFR-008).
- [X] T018 Implement the request-id filter in `backend/src/main/java/com/ainative/ecommerce/common/web/RequestIdFilter.java` (research.md R14).
  - Use a `OncePerRequestFilter` registered ahead of the Spring Security filter chain, so `401` responses get the header too.
  - For every request, generate a new random UUID, put it in the logging context (`MDC` key `requestId`), and return it in the `X-Request-Id` response header. Clear the `MDC` entry when the request ends.
  - Ignore any incoming `X-Request-Id` header, so clients can't inject values into the logs.
  - Add `%X{requestId}` to the log pattern in `backend/src/main/resources/application.yml`.
  - Test it in `backend/src/test/java/com/ainative/ecommerce/common/web/RequestIdFilterTest.java`: the header is present and is a valid UUID, each request gets a different id, an incoming header is ignored, and the `MDC` entry is cleared afterwards.
- [X] T019 Implement the security baseline in `backend/src/main/java/com/ainative/ecommerce/auth/security/SecurityConfig.java` and `.../auth/security/ProblemDetailAuthenticationEntryPoint.java`.
  - Stateless sessions. CSRF disabled for `/api/**` (Bearer-only, research.md R3).
  - Public: `POST /api/v1/auth/login`, `/v3/api-docs/**` and `/swagger-ui/**`. Everything else requires authentication.
  - The entry point returns `401` Problem Details with `WWW-Authenticate: Bearer` (contract `Unauthenticated`).
  - Define a `BCryptPasswordEncoder` bean with strength from `AuthProperties` (research.md R4) (depends on T013, T017).
- [X] T020 Create the integration-test support in `backend/src/test/java/com/ainative/ecommerce/support/`:
  - `PostgresIntegrationTest.java`: a base class with one shared PostgreSQL 16 Testcontainer (`@ServiceConnection`), MockMvc, and a mutable test `Clock` bean.
  - `AuthFixtures.java`: inserts `users` rows with BCrypt (cost 12) hashes for CUSTOMER, ADMIN and DISABLED accounts, and creates `auth_sessions` rows through `SessionTokenService`, returning the raw token.
- [X] T021 [P] Write the unit tests `EmailNormalizerTest` and `SessionTokenServiceTest` in `backend/src/test/java/com/ainative/ecommerce/auth/unit/`. Cover case and spaces, token length (43 characters), uniqueness across calls, and a 64-character lowercase hex hash.
- [X] T022 [P] Write the integration test `MigrationConstraintsIT` in `backend/src/test/java/com/ainative/ecommerce/auth/integration/MigrationConstraintsIT.java`. Flyway applies V1–V2 cleanly, and the database rejects each of these (data-model.md):
  - a duplicate or non-normalized `users.email`;
  - an invalid `users.role` or `users.status`;
  - `auth_sessions.expires_at <= auth_sessions.created_at`;
  - a duplicate `auth_sessions.token_hash`;
  - an orphan `auth_sessions.user_id`.
- [X] T023 [P] Write the ArchUnit rules in `backend/src/test/java/com/ainative/ecommerce/architecture/ArchitectureTest.java`:
  - controllers depend only on an allow-list: their own module's `api` (including DTOs) and `application` packages, `auth.security`, `common`, `java..`, `javax..`, `jakarta..`, `org.springframework..` and `io.swagger.v3.oas.annotations..` (plan.md → Testing Approach; Approval Record #11, #12);
  - `auth.domain` and `auth.infrastructure` aren't accessed from outside `auth`;
  - `common` doesn't depend on feature modules;
  - repositories aren't used by controllers.

  Apply `allowEmptyShould(true)` **only to the controller-related rules**, because no controllers exist until US1. Every other rule keeps ArchUnit's default, which fails when a rule matches no classes. Don't change this setting project-wide (no `archunit.properties` override).

**Checkpoint**: The foundation is ready, and `./mvnw verify` passes T018 (`RequestIdFilterTest`) and T021–T023.

---

## Phase 3: User Story 1 — Log in with email and password (Priority: P1) 🎯 MVP

**Goal**: `POST /api/v1/auth/login` authenticates customers and admins. It returns an opaque
token, valid for 8 hours, with the role. Every failure gets the identical generic `401`,
including disabled accounts with the correct password, and responses take similar time.

**Independent Test**: quickstart.md scenarios A1–A8 and A17, using `AuthFixtures` users and
MockMvc. Nothing from US2–US4 is needed.

### Tests for User Story 1 ⚠️ (write first; must fail)

- [X] T024 [P] [US1] Write the unit test `AuthenticationServiceLoginTest` in `backend/src/test/java/com/ainative/ecommerce/auth/unit/AuthenticationServiceLoginTest.java`. Cover:
  - success for CUSTOMER and ADMIN;
  - `PasswordEncoder.matches` is called **exactly once** on each failure path: unknown email (against the dummy hash), wrong password, disabled account with the correct password, disabled account with a wrong password, an all-whitespace password (never trimmed), and a password over 72 UTF-8 bytes (research.md R4, R6);
  - success persists a session with `auth_sessions.expires_at` = fixed `Clock` now + 8 h (data-model.md; FR-004).
- [X] T025 [P] [US1] Write the integration test `LoginIT` in `backend/src/test/java/com/ainative/ecommerce/auth/integration/LoginIT.java`. Cover:
  - quickstart A1–A7 and A17;
  - the `401` bodies and headers for A4–A7 are byte-identical;
  - `Cache-Control: no-store` on `200`;
  - `400` responses carry `errors[]`;
  - the database holds only the token hash (`auth_sessions.token_hash`), never the raw token;
  - the email `" Jane@Shop.com "` (surrounding spaces, mixed case) logs in to the account `jane@shop.com` with `200`. This proves validation runs after trimming (FR-001);
  - an all-whitespace password gets the normal generic `401`, not `400`.
- [X] T026 [P] [US1] Write the contract test `LoginContractIT` in `backend/src/test/java/com/ainative/ecommerce/auth/integration/LoginContractIT.java`. It checks that `/v3/api-docs` declares `POST /api/v1/auth/login` with the `LoginRequest` and `LoginResponse` schemas and the `200`, `400`, `401` and `429` Problem Details responses in `specs/001-user-authentication/contracts/auth-api.yaml`. It also asserts that the generated `LoginRequest.email` schema has **no** `format` and **no** `maxLength`.

### Implementation for User Story 1

- [X] T027 [P] [US1] Create the request and response DTOs (Java records) in `backend/src/main/java/com/ainative/ecommerce/auth/api/LoginRequest.java` and `.../auth/api/LoginResponse.java`.
  - `LoginRequest`: Bean Validation per data-model.md `LoginRequest.email` and `LoginRequest.password`.
    - The email is **trimmed before Bean Validation runs**: trim it in the record's compact constructor, which runs during deserialization, before `@Valid` checks the object. The format and length checks therefore see the trimmed value.
    - Override the schema for `email` with `@Schema` (the contract's description, no `format`, no `maxLength`), so the generated OpenAPI document matches the contract, which allows surrounding spaces. If springdoc still derives `format` or `maxLength` from the validation annotations, remove them for this field with a springdoc property customizer. T026 is the check.
    - Never trim or otherwise alter `password`; validate it with `@NotEmpty`, not `@NotBlank`.
  - `LoginResponse`: fields per data-model.md `LoginResponse.token`, `LoginResponse.tokenType`, `LoginResponse.expiresAt`, `LoginResponse.role`.
  - Add OpenAPI schema annotations matching the contract.
- [X] T028 [P] [US1] Create the exception `InvalidCredentialsException` in `backend/src/main/java/com/ainative/ecommerce/auth/application/InvalidCredentialsException.java`, extending `ApiException` (T017). It carries status `401`, title `Unauthorized` and detail `Invalid email or password.`, which produce the single generic body of contract `AuthenticationFailed`. Don't change `GlobalExceptionHandler`.
- [X] T029 [US1] Create the public interface `AuthenticationService` (`login(email, password, clientIp)`) in `backend/src/main/java/com/ainative/ecommerce/auth/api/AuthenticationService.java` (the module's public `auth.api` package; moved from `auth.application` in the Phase 4 review, 2026-12-07, to break the `api` ↔ `application` package cycle). Implement it in `.../auth/application/AuthenticationServiceImpl.java` following plan.md → *Request Flows → Login*, steps 2 and 4–7. The rate-limit step 3 and the pair reset are added in US3.
  - Normalize the email with `EmailNormalizer`.
  - Precompute the dummy BCrypt hash at startup, and run exactly one `matches` call on every path.
  - A password over 72 UTF-8 bytes is treated as invalid.
  - A `DISABLED` status (`users.status`) returns the generic failure.
  - Verify the password **outside any transaction**: the user lookup and the single BCrypt check hold no transaction (plan.md → *Request Flows → Login*, step 5).
  - On success, persist the `AuthSession` in **one short transaction** that contains only the writes (the session insert now; the US3 pair reset joins it), with `auth_sessions.expires_at` = now + `auth.session.ttl` (Phase 3 review, 2026-12-06).
  - Return the token, the expiry and `users.role`. (Depends on T012, T015, T016, T019, T027, T028.)
- [X] T030 [US1] Implement `AuthController.login` in `backend/src/main/java/com/ainative/ecommerce/auth/api/AuthController.java`.
  - Take `@Valid @RequestBody LoginRequest`, pass `request.getRemoteAddr()` as the client IP (US3 replaces this with `ClientIpResolver`), and delegate to `AuthenticationService`.
  - Return `200` with `Cache-Control: no-store`.
  - Add OpenAPI operation annotations, `security: []`, and the response codes from the contract (depends on T029).
- [X] T031 [US1] Add login outcome logging (research.md R14) in `backend/src/main/java/com/ainative/ecommerce/auth/application/AuthenticationServiceImpl.java`.
  - Log at INFO with the outcome `SUCCESS` or `FAILURE`, the user id on success only, the client IP and the request id (from the logging context set by T018).
  - Never log the password, the raw token, the token hash, or the supplied email on failure.

**Checkpoint**: US1 is fully functional. T024–T026 pass, and login can be demonstrated through
Swagger UI.

---

## Phase 4: User Story 2 — Use a token, and log out (Priority: P1)

**Goal**: The backend authenticates `Authorization: Bearer` tokens and determines the role
from a valid token (FR-004). It rejects revoked tokens, expired tokens (8 h), and tokens of
accounts disabled after login (FR-003). `POST /api/v1/auth/logout` revokes only the current
session (FR-005).

**Independent Test**: quickstart.md scenarios A14–A16 and A18–A20. Sessions are created with
`AuthFixtures`, so the story doesn't need the US1 endpoint. A14 and A15 may also log in
through US1 when it's available.

### Tests for User Story 2 ⚠️ (write first; must fail)

- [X] T032 [P] [US2] Write the unit test `BearerTokenAuthenticationFilterTest` in `backend/src/test/java/com/ainative/ecommerce/auth/unit/BearerTokenAuthenticationFilterTest.java`. Cover:
  - a missing header, a non-Bearer scheme, or an empty token → no authentication;
  - a valid token → `AuthenticatedUser` in the `SecurityContext` with the right `role`;
  - an unknown token → no authentication.
- [X] T033 [P] [US2] Write the integration test `SessionAndLogoutIT` in `backend/src/test/java/com/ainative/ecommerce/auth/integration/SessionAndLogoutIT.java`. Cover:
  - quickstart A14: logout returns `204`, and reusing the token returns `401`;
  - A15: other sessions still work;
  - A16: a missing, garbage or expired token gets `401` with `WWW-Authenticate: Bearer`;
  - A18: after `users.status` is set to `DISABLED`, the token gets `401`;
  - A19: after the test `Clock` moves forward 8 h, the token gets `401`;
  - A20: `AuthenticationService.authenticate(token)` returns role `CUSTOMER` or `ADMIN`.
- [X] T034 [P] [US2] Write the contract test `LogoutContractIT` in `backend/src/test/java/com/ainative/ecommerce/auth/integration/LogoutContractIT.java`. It checks that `/v3/api-docs` declares `POST /api/v1/auth/logout` with `bearerAuth`, `204` and a `401` Problem Details response, as in `specs/001-user-authentication/contracts/auth-api.yaml`.

### Implementation for User Story 2

- [X] T035 [P] [US2] Create the public principal record `AuthenticatedUser(userId, role, sessionId)` (data-model.md → `AuthenticatedUser`) in `backend/src/main/java/com/ainative/ecommerce/auth/api/AuthenticatedUser.java`, in the public `auth.api` package next to `Role` (moved from `auth.security` in the Phase 4 review, 2026-12-07, to break the `application` ↔ `security` package cycle). It's the only auth type other modules may depend on.
- [X] T036 [US2] Add a valid-session lookup to `backend/src/main/java/com/ainative/ecommerce/auth/infrastructure/AuthSessionRepository.java`. It finds a session by `auth_sessions.token_hash` where `auth_sessions.revoked_at IS NULL`, `auth_sessions.expires_at > :now`, and the joined `users.status = 'ACTIVE'` (data-model.md → *A session is valid when*). `:now` comes from the injected `Clock`.
- [X] T037 [US2] Add `authenticate(rawToken) → Optional<AuthenticatedUser>` and `logout(sessionId)` to `backend/src/main/java/com/ainative/ecommerce/auth/api/AuthenticationService.java` and `.../auth/application/AuthenticationServiceImpl.java`.
  - `authenticate` hashes the token with `SessionTokenService` and uses the T036 lookup.
  - `logout` sets `auth_sessions.revoked_at` = now on that session only, in one `@Transactional` method (depends on T035, T036).
- [X] T038 [US2] Implement `BearerTokenAuthenticationFilter` (a `OncePerRequestFilter`) in `backend/src/main/java/com/ainative/ecommerce/auth/security/BearerTokenAuthenticationFilter.java`. Register it in `.../auth/security/SecurityConfig.java` before `AnonymousAuthenticationFilter`. Unauthenticated requests to protected paths go to `ProblemDetailAuthenticationEntryPoint` (depends on T037).
- [X] T039 [US2] Implement `AuthController.logout` in `backend/src/main/java/com/ainative/ecommerce/auth/api/AuthController.java`. It takes `@AuthenticationPrincipal AuthenticatedUser`, delegates to `AuthenticationService.logout(sessionId)`, and returns `204`. Add OpenAPI annotations with `bearerAuth` (depends on T037, T038).

**Checkpoint**: US1 and US2 both work on their own, and T032–T034 pass.

---

## Phase 5: User Story 3 — Login rate limiting (Priority: P2)

**Goal**: Two sliding-window limits apply (FR-006):
- 5 failures per 15 minutes per email + IP, reset on success;
- 5 failures per 15 minutes per IP, never reset.

They treat registered and unknown emails identically. Limited requests get a generic `429`.
The client IP honors `X-Forwarded-For` only from trusted proxies. Failure records are
deleted after 24 h (NFR-003).

**Independent Test**: quickstart.md scenarios A9–A13d. US3 depends on the US1 login flow,
because it extends `AuthenticationServiceImpl.login`.

### Tests for User Story 3 ⚠️ (write first; must fail)

- [X] T040 [P] [US3] Write the unit test `ClientIpResolverTest` (research.md R8; quickstart A13c) in `backend/src/test/java/com/ainative/ecommerce/common/web/ClientIpResolverTest.java`. It tests the `TrustedProxyClientIpResolver` implementation (T046). Cover:
  - an untrusted remote address → `X-Forwarded-For` is ignored;
  - a trusted remote address → the header is read right to left, skipping trusted entries;
  - a forged left-most entry is ignored;
  - a header made only of trusted entries, or a missing header → the remote address;
  - an invalid entry → the remote address;
  - IPv6 addresses;
  - an empty `auth.trusted-proxies` list by default.
- [X] T041 [P] [US3] Write the unit test `LoginRateLimiterTest` in `backend/src/test/java/com/ainative/ecommerce/auth/unit/LoginRateLimiterTest.java`. Cover:
  - each limit blocks at 5 failures;
  - the window boundary at exactly 15 min, with a fixed `Clock`;
  - a pair reset doesn't change the per-IP count;
  - rate-limited and `400` requests aren't recorded.
- [X] T042 [P] [US3] Write the integration test `RateLimitIT` in `backend/src/test/java/com/ainative/ecommerce/auth/integration/RateLimitIT.java`. Use MockMvc `remoteAddr` and headers. Cover:
  - quickstart A9 and A10;
  - A11: identical `429` bodies, and `login_attempts` rows recorded identically for registered and unknown emails;
  - A12, A13, A13a and A13b;
  - A13c: the IP is recorded in `login_attempts.ip_address` according to trust;
  - the account's `users.status` is unchanged after limiting;
  - A17: `400` validation responses (missing email, malformed email, empty password) insert no `login_attempts` row and don't count towards either limit; after more than 5 of them from one IP, a valid login from that IP still gets `200`.
- [X] T043 [P] [US3] Write the integration test `LoginAttemptRetentionIT` (quickstart A13d) in `backend/src/test/java/com/ainative/ecommerce/auth/integration/LoginAttemptRetentionIT.java`. Invoke the retention task directly: rows with `login_attempts.attempted_at` older than 24 h are deleted, and newer rows remain.

### Implementation for User Story 3

- [X] T044 [US3] Create the Flyway migration `backend/src/main/resources/db/migration/V3__create_login_attempts.sql` for these columns, with their constraints and the three indexes from data-model.md: `login_attempts.id`, `login_attempts.email`, `login_attempts.ip_address`, `login_attempts.attempted_at`, `login_attempts.pair_reset_at`. Extend `MigrationConstraintsIT` (T022) to cover the `login_attempts.pair_reset_at` `CHECK`.
- [X] T045 [P] [US3] Create the entity `LoginAttempt` in `backend/src/main/java/com/ainative/ecommerce/auth/domain/LoginAttempt.java`, mapping `login_attempts.*` (data-model.md). Map `login_attempts.ip_address` as `INET` through a Hibernate column type or converter. Create `LoginAttemptRepository` in `.../auth/infrastructure/LoginAttemptRepository.java` with four queries from data-model.md → *Counting rules*:
  - `countPairFailures(email, ip, windowStart)`;
  - `countIpFailures(ip, windowStart)`;
  - `markPairReset(email, ip, now)`;
  - `deleteOlderThan(cutoff)`.
- [X] T046 [P] [US3] Create the interface `ClientIpResolver` (`resolve(HttpServletRequest) → String`) in `backend/src/main/java/com/ainative/ecommerce/common/web/ClientIpResolver.java`. Implement it as `TrustedProxyClientIpResolver` (research.md R8) in `backend/src/main/java/com/ainative/ecommerce/common/web/TrustedProxyClientIpResolver.java`, with `IpLiterals` (IP literal parsing without DNS) next to it. The implementation parses its trusted-proxy list as IPv4 and IPv6 CIDR ranges, using the JDK only. It takes that list as a constructor argument, because `common` never depends on `auth`. Register the bean in `.../auth/security/SecurityConfig.java` from `auth.trusted-proxies` (plan.md Approval Record #16, Phase 5 review, 2026-12-07; it supersedes #15, which had put the interface in `auth.api` and the implementation in `auth.security`).
- [X] T047 [US3] Implement `LoginRateLimiter` (research.md R7) in `backend/src/main/java/com/ainative/ecommerce/auth/application/LoginRateLimiter.java`:
  - `checkAllowed(email, ip)` throws `TooManyAttemptsException`;
  - `recordFailure(email, ip)` runs with `@Transactional(propagation = REQUIRES_NEW)`;
  - `resetPair(email, ip)` joins the caller's transaction (`Propagation.MANDATORY`, so it fails if no transaction is open).

  It uses `AuthProperties` and the `Clock` (depends on T045).
- [X] T048 [US3] Create `TooManyAttemptsException` in `backend/src/main/java/com/ainative/ecommerce/auth/application/TooManyAttemptsException.java`, extending `ApiException` (T017). It carries status `429`, title `Too Many Requests` and detail `Too many attempts. Please try again later.`, which produce the single generic body of contract `TooManyAttempts`, with no `Retry-After` header. Don't change `GlobalExceptionHandler`.
- [X] T049 [US3] Integrate rate limiting into `backend/src/main/java/com/ainative/ecommerce/auth/application/AuthenticationServiceImpl.java`, following plan.md → *Request Flows → Login* steps 3, 6 and 7.
  - Call `checkAllowed` before the user lookup.
  - Call `recordFailure` on every counted failure.
  - Call `resetPair` in the same transaction as session creation.
  - Log the `RATE_LIMITED` outcome (R14).

  Update `.../auth/api/AuthController.java` to use the `ClientIpResolver` interface from `common.web` instead of `getRemoteAddr()` (depends on T046, T047, T048).
- [X] T050 [US3] Implement `LoginAttemptRetentionTask` (`@Scheduled(fixedDelayString = "${auth.rate-limit.cleanup-interval}")`, deleting rows older than `auth.rate-limit.retention`) in `backend/src/main/java/com/ainative/ecommerce/auth/application/LoginAttemptRetentionTask.java`. Enable scheduling in `.../auth/application/AuthSchedulingConfig.java` (`@EnableScheduling`). Add a code comment that references plan.md → *Open Issues* #3 (depends on T045).

**Checkpoint**: US1–US3 work, and T040–T043 pass.

---

## Phase 6: User Story 4 — Browser login and logout (Priority: P3)

**Goal**: A Next.js login page and logout action. Server-side Route Handlers hold the token
in a `__Host-session` cookie (`HttpOnly`, `Secure`, `SameSite=Strict`) and protect state
changes with an Origin check and a JSON-only check (research.md R3; ADR-002).

**Independent Test**: quickstart.md A21–A23 run as Vitest tests with the backend client
mocked. The Playwright journey (T058) needs US1 and US2 running.

### Tests for User Story 4 ⚠️ (write first; must fail)

- [X] T051 [P] [US4] Write a unit test for the CSRF guard in `frontend/tests/security/csrf.test.ts` (quickstart A22, A23). This is the first task that adds frontend tests, so it also removes the temporary `--passWithNoTests` flag from the `test` script in `frontend/package.json`; `npm test` must then fail when no tests are found (Phase 1 review, 2026-12-06; see T004). Cover:
  - a matching `Origin` → allowed;
  - a foreign `Origin`, or a foreign `Referer` with no `Origin`, or neither header → `403` Problem Details;
  - a non-JSON `Content-Type` → `415` Problem Details (`application/problem+json`).
- [X] T052 [P] [US4] Write unit tests for the Route Handlers in `frontend/tests/api/auth-login-route.test.ts` and `frontend/tests/api/auth-logout-route.test.ts`, with the backend client mocked. Cover:
  - A21: the login route sets `Set-Cookie: __Host-session=…; HttpOnly; Secure; SameSite=Strict; Path=/; Max-Age=` derived from `expiresAt`;
  - the response body never contains the token;
  - backend `401` and `429` responses are passed through as generic messages;
  - the CSRF guard runs before the backend is called;
  - logout clears the cookie (`Max-Age=0`) even when the backend returns `401`.
- [X] T053 [P] [US4] Write component tests in `frontend/tests/components/LoginForm.test.tsx`. Cover the validation messages, the generic failure message for `401`, the "too many attempts" message for `429`, and that the form posts JSON to `/api/auth/login`.

### Implementation for User Story 4

- [X] T054 [P] [US4] Implement the CSRF guard (research.md R3) in `frontend/src/lib/security/csrf.ts`. It compares `Origin` (falling back to the origin of `Referer`) exactly against `APP_ORIGIN`, returns `403` Problem Details otherwise, and requires `Content-Type: application/json` (`415` Problem Details otherwise).
- [X] T055 [P] [US4] Implement the session cookie helpers in `frontend/src/lib/security/sessionCookie.ts`. They set and clear `__Host-session` with the attribute table in research.md R3, with `Max-Age` = seconds until `LoginResponse.expiresAt` (data-model.md).
- [X] T056 [P] [US4] Implement the server-only backend client in `frontend/src/lib/api/backendClient.ts`. It provides `login(email, password)` and `logout(token)` against `BACKEND_API_URL`.
  - Forward the incoming request's `X-Forwarded-For` chain unchanged, so the backend's right-to-left trusted-proxy walk (research.md R8) finds the browser IP. This is an approved deviation; see plan.md → *Deviation: X-Forwarded-For handling*.
  - Never import it from client components. It imports `server-only`, so the Next.js build fails if a client component imports it, and ESLint also forbids it in `src/components/**` (`frontend/eslint.config.mjs`) (Phase 6 review, 2026-12-08; plan.md → Approval Record #17).
  - Supplementary unit tests (Phase 6 implementation, 2026-12-08): `frontend/tests/api/backendClient.test.ts` (X-Forwarded-For forwarded unchanged, status mapping) and `frontend/tests/security/sessionCookie.test.ts` (T055 attributes, `Max-Age` rounding, token check). Route Handlers and the CSRF guard return Problem Details through `frontend/src/lib/api/problemDetails.ts`.
- [X] T057 [US4] Implement the Route Handlers `frontend/src/app/api/auth/login/route.ts` and `frontend/src/app/api/auth/logout/route.ts`, following plan.md → *Request Flows → Frontend Route Handlers* (depends on T054, T055, T056).
  - Run the CSRF guard first.
  - Login returns only `role` and `expiresAt` to the browser.
  - Logout always clears the cookie.
- [X] T058 [P] [US4] Write the end-to-end test `frontend/e2e/auth.spec.ts` (critical journey). Log in through `/login` → the "session cookie present" state is visible → log out → the cookie is gone, and the captured old token gets `401` from backend logout. Seed accounts with a backend test-profile fixture or direct SQL, as quickstart.md → *Test accounts* describes.
  - Implemented with direct SQL through `docker exec <container> psql` in `frontend/e2e/support/database.ts` (no new dependency); see quickstart.md → *Test accounts* for the variables.
- [X] T059 [P] [US4] Implement the reusable components `frontend/src/components/auth/LoginForm.tsx` (client component; posts JSON to `/api/auth/login`; shows generic messages) and `frontend/src/components/auth/LogoutButton.tsx` (posts to `/api/auth/logout`). Style them with Tailwind.
- [X] T060 [US4] Create the pages `frontend/src/app/login/page.tsx` (renders `LoginForm` and redirects to `/` on success) and `frontend/src/app/page.tsx` (a server component that shows a "session cookie present" state when the `__Host-session` cookie exists, plus `LogoutButton`. It doesn't check the session with the backend, so the label must not claim the session is valid) (depends on T059).

**Checkpoint**: All stories work. T051–T053 pass, and T058 passes against the running stack.

---

## Phase 7: Polish & Cross-Cutting Concerns

- [ ] T061 [P] Write the integration test `LoggingSecretsIT` (quickstart.md §4) in `backend/src/test/java/com/ainative/ecommerce/auth/integration/LoggingSecretsIT.java`. Capture logs during quickstart A1, A4, A5, A9 and A14, and assert that the password, the raw token, the token hash, and the email from failed attempts never appear.
- [ ] T062 [P] Create `docs/deployment-checklist.md` with the deferred verification items from plan.md → *Deferred Verification*:
  - NFR-002 HTTPS: HTTP is redirected or refused, HSTS is set, and the `__Host-session` cookie is sent over HTTPS only;
  - per-environment `AUTH_TRUSTED_PROXIES` includes the Next.js server and the edge proxy;
  - the Next.js server is never directly internet-facing, and a trusted edge proxy sets `X-Forwarded-For` (plan.md → *Deviation: X-Forwarded-For handling*);
  - branch protection on `main` requires the CI checks (manual GitHub setting; quickstart.md → *CI*);
  - GitHub secret scanning and push protection are enabled (manual GitHub setting; quickstart.md → *CI*);
  - `APP_ORIGIN` is set to the exact public HTTPS origin in every environment (Phase 6 review, 2026-12-08);
  - the `__Host-session` cookie is `Secure` and the site is served over HTTPS, so the cookie is never sent over plain HTTP (Phase 6 review, 2026-12-08).
- [ ] T063 Run the full validation in `specs/001-user-authentication/quickstart.md`: `./mvnw verify` in `backend/`, `npm run typecheck && npm run lint && npm test` in `frontend/`, and `npx playwright test e2e/auth.spec.ts`. Record the commands and their output.
- [ ] T064 Write the completion report in the PR description, as constitution *AI Agent Governance* requires. List:
  - the files changed;
  - the tests executed, with their output;
  - the tests not executed (NFR-002 HTTPS, deferred);
  - the flagged items from plan.md → *Open Issues* (the overlapping rate-limit thresholds, and the `@Scheduled` task).

---

## Dependencies & Execution Order

### Phase Order (sequential, one phase at a time)

```text
Phase 1 Setup → Phase 2 Foundational → Phase 3 US1 → Phase 4 US2
             → Phase 5 US3 → Phase 6 US4 → Phase 7 Polish
```

Start a phase only after the previous phase's **Checkpoint** is met, meaning its tests pass
with the commands and output recorded.

### Phase Dependencies

- **Setup (Phase 1)**: none.
- **Foundational (Phase 2)**: needs Setup. Blocks every story.
- **US1 (Phase 3)**: needs Foundational.
- **US2 (Phase 4)**: needs Foundational. It extends `AuthenticationService` and
  `AuthController`, which US1 creates.
- **US3 (Phase 5)**: needs US1, because it extends the login flow.
- **US4 (Phase 6)**: the Vitest tasks need only Setup, since the backend is mocked. The
  end-to-end test T058 needs US1 and US2 running.
- **Polish (Phase 7)**: needs every story.

### Within Each Phase

- Run tasks in ID order.
- Write the tests first and confirm they FAIL.
- Then entities and DTOs → repositories → services → controllers or handlers → logging.

### Independent Tasks (`[P]`, informational)

These tasks have no dependency on one another, so their order within the phase could
change without breaking anything. They are still run sequentially.

- Setup: T003–T006.
- Foundational: T009–T011, T013–T016, T021–T023.
- US1: T024–T026, T027–T028.
- US2: T032–T035.
- US3: T040–T043, T045–T046.
- US4: T051–T056, T058–T059.
- Polish: T061–T062.

---

## Implementation Strategy

### MVP First (User Story 1)

1. Complete Phase 1 (Setup) and Phase 2 (Foundational).
2. Complete Phase 3 (US1): the login API, with generic errors and timing protection.
3. **STOP and VALIDATE**: run T024–T026 and check A1–A8 and A17 through Swagger UI.
4. Note: the MVP has **no rate limiting** (US3). Don't deploy it anywhere it can be reached
   from the internet until US3 is complete.

### Incremental Delivery (sequential)

1. Setup + Foundational → foundation ready.
2. US1 → login API (MVP, internal demo).
3. US2 → token use and logout.
4. US3 → rate limiting. The backend is then ready to deploy (subject to the deferred HTTPS
   verification).
5. US4 → browser UI and the end-to-end journey.
6. Polish → logging check, deployment checklist, full quickstart run, completion report.

---

## Notes

- [P] tasks touch different files and have no dependencies on incomplete tasks.
- Story labels trace each task to the FR groupings in the table at the top.
- No task adds a dependency beyond those approved in plan.md → *Approval Record* #6 and #17.
- Commit after each task or logical group, referencing `specs/001-user-authentication/spec.md`.
- Constraint details live in `data-model.md`. Tasks cite fields instead of copying rules.
