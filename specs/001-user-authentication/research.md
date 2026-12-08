# Research: User Authentication

**Feature**: `001-user-authentication` | **Date**: 2026-12-04 | **Plan**: [plan.md](./plan.md)

This file settles the unknowns found in the plan's Technical Context. Each entry gives the
decision, why it was chosen, and the alternatives considered. Entries marked **✅ Approved**
were *Ask First* items, or `docs/architecture.md` §14 decisions, and were approved in the
plan review on 2026-12-04. The approvals are recorded in `spec.md` → Clarifications → *Plan
review decisions*, and in ADR-002.

---

## R1. Authentication token type ✅ Approved (ADR-002)

**Decision**: Use an **opaque, random bearer token** backed by a server-side session record.

- At login the backend generates 32 bytes from `SecureRandom` and returns them to the client
  once, encoded as base64url (43 characters).
- Only the **SHA-256 hash** of the token is stored, in `auth_sessions.token_hash`. The raw
  token is never stored or logged.
- On each request, a Spring Security filter hashes the presented token and looks up the
  session. The session is valid only if it is not revoked and not expired, and its user is
  `ACTIVE`.
- The system determines the user's role from a valid token (FR-004, as amended in the
  plan review) through this server-side lookup: token → session → user → role. The login
  response also returns `role`, so clients and tests can see it.

**Rationale**:
- FR-005 requires the server to reject a logged-out token **immediately** and to leave the
  user's other sessions valid. That needs per-session server-side state whatever the token
  format.
- Once a database lookup happens on every request anyway, a self-contained token adds
  complexity and gives no statelessness benefit.
- Opaque tokens carry no readable claims. A leaked token reveals nothing, and revocation is
  a single `UPDATE`.
- Storing only a hash means a database leak doesn't yield usable tokens.

**Alternatives considered**:
- *JWT with role claim plus a revocation denylist (`jti`)*: it meets FR-004 literally, since
  the role is inside the token. But it still needs a database lookup on every request for
  FR-005, and it adds key management (signing-key rotation, algorithm choice). It was
  rejected as more complex with no benefit here. The plan review amended FR-004 to "the
  system shall determine the authenticated user's role from a valid token", which removes
  any need for an in-token role claim.
- *Server-side HTTP session (`JSESSIONID`)*: this ties the API to cookies and needs CSRF
  protection and a session store. It was rejected because it fits a separate REST
  frontend poorly.

## R2. Token lifetime ✅ Approved (recorded in spec FR-004 and Clarifications)

**Decision**: Use a fixed **absolute lifetime of 8 hours** from login, with no refresh and no
sliding extension. Set it with `auth.session.ttl` (default `PT8H`). After it expires the
user logs in again.

**Rationale**: This is the simplest model that meets the spec. The spec defines no refresh
flow, and a refresh flow would be a new requirement. Eight hours covers a working day or
shopping session and limits the exposure of a stolen token.

**Alternatives considered**:
- Short access token plus refresh token: it isn't in the spec and adds a second token
  lifecycle.
- Idle timeout: it needs a write on every request to update `last_used_at`. It can be added
  later without changing the schema's shape.

## R3. How the client sends the token, frontend storage and CSRF ✅ Approved

**Decision**:
- **Backend API**: the token is sent only as `Authorization: Bearer <token>`. The backend
  sets no cookies, so Spring Security CSRF protection is disabled for `/api/**`. A
  cross-site request can't attach a Bearer header, so no CSRF risk exists at this layer.
- **Frontend (Next.js)**: the browser never holds the raw token in JavaScript.
  - **Login**: the login form posts to the Next.js **Route Handler**
    `POST /api/auth/login`. The handler calls the backend login API on the server and
    stores the token in the session cookie.
  - **Authenticated calls**: server-side code (Route Handlers or Server Components) reads
    the cookie and forwards it to the backend as a Bearer header.
  - **Logout**: `POST /api/auth/logout` calls the backend logout API and then clears the
    cookie with `Max-Age=0` and the same attributes.
- **Session cookie attributes** (all required):

  | Attribute | Value | Why |
  |---|---|---|
  | Name | `__Host-session` | The `__Host-` prefix makes the browser require `Secure`, `Path=/` and no `Domain`, so subdomains can't set or overwrite it. |
  | `HttpOnly` | set | Scripts, including ones injected through XSS, can't read it. |
  | `Secure` | set | Sent only over HTTPS. Browsers treat `http://localhost` as secure, so local development still works. |
  | `SameSite` | `Strict` | Not sent on cross-site requests. |
  | `Path` | `/` | Required by the `__Host-` prefix. |
  | `Max-Age` | Seconds until the backend's `expiresAt` (8 h at most) | The cookie never outlives the token. |

- **CSRF protection for routes that change state**: every Next.js Route Handler that isn't
  `GET`/`HEAD` (at present `/api/auth/login` and `/api/auth/logout`) must pass both checks
  below *before* doing anything else:
  1. **Origin check**: the `Origin` request header must exactly match the configured
     application origin (`APP_ORIGIN`, for example `https://shop.example.com`). If `Origin`
     is missing, the handler falls back to the origin taken from `Referer`. If neither is
     present, or neither matches, it rejects the request with `403` Problem Details. This
     check also blocks *login CSRF*, where an attacker logs a victim into the attacker's
     account. `SameSite` can't prevent that, because no cookie exists yet.
  2. **Content type**: the request must have `Content-Type: application/json`, otherwise
     it gets `415`. A cross-origin `fetch` with a JSON body needs a CORS preflight, which
     the app never approves, and a plain HTML form can't send JSON.

  `SameSite=Strict` is kept as defense in depth. Server Actions aren't used for these
  flows; if any are added later, they must apply the same Origin check.
- **Client IP forwarding**: the backend now sees the Next.js server as the client for
  login calls. The handler forwards the incoming `X-Forwarded-For` header unchanged (set by
  the trusted edge proxy; see plan.md → *Deviation: X-Forwarded-For handling*), and the
  backend must list the Next.js server and the edge proxy as trusted proxies (see
  [R8](#r8-client-ip-resolution-and-trusted-proxies--approved)).

**Rationale**:
- Scripts injected through XSS can't read an `HttpOnly` cookie, unlike `localStorage` or
  `sessionStorage`.
- `SameSite=Strict` plus a strict Origin check is the OWASP-recommended layered CSRF
  defense for cookie-authenticated endpoints. It needs no token synchronization.
- The frontend still talks to the backend only through its REST API (architecture §4.1),
  and never to the database.

**Alternatives considered**:
- Token in `localStorage`: it can be stolen through XSS. Rejected.
- A synchronizer or double-submit CSRF token: it adds state and plumbing. The Origin check
  combined with `SameSite=Strict` gives equivalent protection for same-origin JSON
  endpoints. It can be added later if a non-JSON form endpoint is ever introduced.
- The backend sets the cookie directly: the backend would then need CSRF protection and
  cookie settings that work across origins. Rejected.

## R4. Password hashing

**Decision**: Use Spring Security `BCryptPasswordEncoder` with **cost factor 12**. Set it with
`auth.password.bcrypt-strength`.

- The `password_hash` column is `VARCHAR(100)`. A BCrypt hash is 60 characters, and the
  extra room allows a later move to an encoder that adds a `{bcrypt}` prefix.
- **72-byte limit**: BCrypt only uses the first 72 bytes of a password, and Spring
  Security 6.3+ rejects longer input. At login, a password longer than 72 bytes (UTF-8) is
  treated as **invalid credentials** (generic `401`). It still goes through a dummy hash
  comparison (see R6), so the response timing stays the same.
- Registration, a separate feature, must enforce the same limit.

**Rationale**: The user specified BCrypt. Cost 12 takes about 200–300 ms per hash on current
server hardware, which slows guessing without making login noticeably slow. The constitution
(§VI) requires salted, adaptive hashes, and BCrypt is both.

**Alternatives considered**: Argon2id is stronger against GPU attacks but needs an extra
library (Bouncy Castle). It wasn't requested.

## R5. Email normalization and uniqueness (FR-001)

**Decision**: Normalize every email with `trim()` then `toLowerCase(Locale.ROOT)` in a single
shared component.

- The login path, the rate limiter, and (later) registration all use this same component.
- `users.email` stores **only the normalized form**. It has a `UNIQUE` constraint and a
  `CHECK (email = lower(btrim(email)))` constraint.

**Rationale**: One place does the normalization, so login matching and per-email rate
limiting can't drift apart (FR-001, FR-006). The database constraint stops accounts whose
emails differ only by case or surrounding spaces from being created, even by code paths that
skip the service.

**Alternatives considered**:
- `CITEXT` column: this needs a PostgreSQL extension. It's a schema and extension decision,
  and it isn't needed.
- Functional unique index on `lower(email)` with the original case stored: this keeps the
  display case. Registration hasn't asked for that. Rejected under YAGNI.

**Known limitation**: Java's `Locale.ROOT` lowercasing and PostgreSQL's `lower()` give the
same results for ASCII. For non-ASCII emails the results can differ, and the `CHECK`
constraint would then reject the insert. Registration must handle that; login is not
affected.

## R6. Hiding whether an email is registered: timing and errors (NFR-003)

**Decision**:
- At startup, compute a **dummy BCrypt hash** with the same cost factor and keep it in
  memory.
- When the email is unknown, run `passwordEncoder.matches(suppliedPassword, dummyHash)` and
  return the generic `401`.
- The login flow runs exactly one BCrypt comparison for every attempt that reaches the
  credential check:
  - unknown email
  - wrong password
  - correct password on a disabled account
  - over-length password
- Every failure returns a byte-identical `401` body. Rate-limit rejections return a
  byte-identical `429` body.

**Rationale**: BCrypt dominates the request time. One comparison on every path makes response
times similar without adding artificial delays.

**Verification approach**: "Similar time" has no number in the spec, so timing isn't
asserted with wall-clock thresholds, which would make tests flaky. Instead:
1. A unit test checks that the password encoder's `matches` is called **exactly once** for
   each failure path, including an unknown email.
2. An integration test checks that the `401` responses for an unknown email, a wrong
   password, and a disabled account are identical in status, headers, and body.
3. An optional, non-blocking timing check compares median latencies and logs the result.

## R7. Login rate limiting (FR-006): storage and algorithm ✅ Approved with changes

**Decision**: use a **PostgreSQL-backed sliding window** with two independent limits.

| Limit | Key | Threshold | Reset by successful login? |
|---|---|---|---|
| **Email + IP limit** | (normalized email, client IP) | 5 failures / 15 min | **Yes**, for that email + IP pair only |
| **Per-IP limit** | client IP | 5 failures / 15 min | **Never** |

- **Recording**: each counted failure inserts a row into `login_attempts`: the normalized
  email, the client IP, `attempted_at`, and a nullable `pair_reset_at`.
- **Check**: before checking credentials, the service runs two counts over the last 15
  minutes:
  1. failures for this (email, IP) pair where `pair_reset_at IS NULL`;
  2. all failures for this IP, ignoring `pair_reset_at`.

  If either count is 5 or more, the service returns `429` with the generic "too many
  attempts" error and does **not** check the password.
- **Reset on success**: in the same transaction that creates the session, the service sets
  `pair_reset_at = now()` on that pair's rows that aren't yet reset. Rows aren't deleted,
  so the per-IP count can't drop. Other IPs' rows for the same email are left alone.
- **Victim protection**: because the email limit is keyed by email + IP, an attacker
  failing against a victim's email from their own IP can't block the victim, who logs in
  from a different IP.
- **Unknown emails (NFR-003)**: unknown emails are recorded, counted and limited exactly
  like registered ones. The check runs before the user lookup, and `login_attempts.email`
  has no foreign key. The only difference is the success reset, which is unreachable for an
  unknown email. It shows nothing to an attacker who doesn't already hold the correct
  password.
- **Failures counted**: unknown email, wrong password, disabled account (even with the
  correct password, as FR-006 requires), and over-length password.
  - *Not* counted: rejections caused by the rate limit itself, so being blocked doesn't
    extend the block, and `400` validation errors, which never reach the credential check.
- **Configuration**: `auth.rate-limit.max-failures-per-email-ip=5`,
  `auth.rate-limit.max-failures-per-ip=5`, `auth.rate-limit.window=PT15M`.
- **Recording failures**: each failure is written in its **own transaction**
  (`REQUIRES_NEW`), so it stays committed when the request ends with `401`.
- **Retention** (NFR-003): a scheduled task in the auth module deletes
  `login_attempts` rows with `attempted_at < now() − 24 h`. It runs every hour
  (`auth.rate-limit.retention=PT24H`, `auth.rate-limit.cleanup-interval=PT1H`), so a row
  lives at most about 25 hours.
  - The task is idempotent: one `DELETE … WHERE attempted_at < :cutoff`, backed by an index
    on `attempted_at`. Running it on several instances at once is harmless.
  - It uses Spring's built-in `@Scheduled`. This adds no job framework, so it doesn't
    pre-empt the deferred "background job processing" decision (architecture §14). Flag it
    in the PR.
- **Accepted limitation**: two parallel requests can both see 4 failures and both go ahead,
  so a burst can slightly exceed a limit. Sequential behavior, which the acceptance criteria
  test, is exact.

**⚠ Open issue (recorded at the reviewer's direction, to tune later)**: with both
thresholds at 5, the **per-IP limit always triggers no later than the email + IP limit**.
Every pair failure is also an IP failure, and the IP count is never reset. Two
consequences:
- The email + IP limit never fires on its own while the thresholds are equal.
- The success reset has no effect that a user can see: after 4 failures, a success, and 1
  more failure, the IP is still blocked.

Users behind shared networks (NAT, offices, mobile carriers) also share one per-IP budget.
The design keeps the two limits separate and configurable, so raising
`max-failures-per-ip` later needs only a configuration change. It needs no schema or code
change, but it does need a spec amendment to FR-006.

**Trade-off of keying the email limit by IP (accepted)**: an attacker spreading guesses
against one account across many IPs isn't stopped by the email limit. Each IP gets 5
failures per 15 minutes. BCrypt cost 12 and the per-IP limit slow this down. Account-level
defenses such as MFA are out of scope.

**Rationale**:
- It needs no new infrastructure.
- It works correctly when several backend instances run, because all of them share the
  database.
- It is transactional and easy to test with Testcontainers.

**Alternatives considered**:
- In-memory Bucket4j or Caffeine: limits are per instance, so they break when scaling out,
  and it adds a dependency.
- Redis: it's a new external service, which falls under Ask First, and isn't justified at
  the current scale.
- Deleting rows on success: rejected, because it would also lower the per-IP count, which
  must never be reset.

## R8. Client IP resolution and trusted proxies ✅ Approved

**Decision**: a single `ClientIpResolver` component works out the client IP for rate
limiting. It lives in the shared `common.web` package, because client IP resolution is
application-wide; the auth module configures it from `auth.trusted-proxies` (plan.md
Approval Record #16, Phase 5 review, 2026-12-07).

1. Start with the connection address (`HttpServletRequest.getRemoteAddr()`).
2. If that address is **not** in the configured trusted-proxy list
   (`auth.trusted-proxies`, a list of CIDR ranges from the environment variable
   `AUTH_TRUSTED_PROXIES`, **empty by default**), use it and **ignore**
   `X-Forwarded-For` entirely.
3. If it **is** trusted, read `X-Forwarded-For` **from right to left**, skipping addresses
   that are also trusted proxies. The first untrusted address is the client IP. If the
   header is missing or every entry is trusted, use the connection address.
4. If an `X-Forwarded-For` entry isn't a valid IP literal, stop processing the header and
   fall back to the connection address.

Spring's global forwarded-header handling stays **off**
(`server.forward-headers-strategy=none`). Tomcat's `RemoteIpValve` is not used, because
its default `internal-proxies` setting trusts all private address ranges.

**Deployment requirement**: the Next.js server calls the backend login API on the server
side (R3), so the backend sees the Next.js server as the connection address.
- The Next.js server and the edge proxy in front of it must both be listed in
  `AUTH_TRUSTED_PROXIES`. If they aren't, every user shares one IP, and the per-IP limit
  blocks everyone.
- The Next.js Route Handler forwards the incoming `X-Forwarded-For` header **unchanged**.
  The edge proxy has already appended the browser's IP, and the right-to-left walk finds it
  (plan.md → *Deviation: X-Forwarded-For handling*).
- **The Next.js server must never be directly internet-facing; a trusted edge proxy must
  set X-Forwarded-For.**
- The exact values belong to the deferred deployment architecture (architecture §14) and
  the deployment checklist.

**Rationale**: trusting forwarded headers from any caller would let attackers fake their IP
and get around the per-IP limit. Reading from the right means only entries added by known
proxies are believed.

## R9. API error format (constitution §V: "shared error response structure") ✅ Approved

**Decision**: Use **RFC 9457 Problem Details** (`application/problem+json`) for every error.
Spring Boot 3 supports it natively through `ProblemDetail` and
`spring.mvc.problemdetails.enabled`. A single `@RestControllerAdvice` in a shared `common`
package maps exceptions to problem responses. Validation errors add an `errors` array with
`field` and `message` entries.

Feature modules signal API errors by extending a shared `ApiException` base type
(`common.error`) that carries the HTTP status, title and detail. The shared handler handles
`ApiException` and never references feature-module classes, so `common` stays independent
of feature modules (architecture test T023).

**Rationale**: It's a standard format with built-in framework support. This is the
project's first API, so this feature **sets the project-wide convention**. It is now
recorded in `docs/architecture.md` §9 (API Standards).

**Alternatives considered**: A custom `{code, message, details}` envelope. It's non-standard
and needs more code.

## R10. API path and versioning

**Decision**: Use the prefix `/api/v1/auth`, with `POST /api/v1/auth/login` and
`POST /api/v1/auth/logout`.

**Rationale**: Architecture §9 says to "apply API versioning when required". Adding `v1` now
costs nothing and avoids a breaking rename later. `logout` is a `POST` because it changes
server state.

## R11. Rejecting tokens of disabled accounts ✅ Approved (FR-003 amended)

**Decision**: request authentication rejects a token whose user is now `DISABLED`
(`401`), even if the session hasn't expired. The plan review made this a requirement:
FR-003 now says tokens issued before an account was disabled are rejected once the account
is disabled. A matching acceptance scenario was added (quickstart A18).

**Rationale**: the check is part of the same session lookup query (a join on `users`), so
it adds no cost, and it takes effect immediately, with no need to revoke each session.

## R12. Build and project tooling

**Decision**:
- **Backend**: a Maven project in `backend/` with the Spring Boot 3.x parent and Java 21
  toolchain. The Spring Boot starters are `web`, `security`, `data-jpa` and `validation`,
  plus `flyway-core`, `flyway-database-postgresql` and the `postgresql` driver.
- **Frontend**: `frontend/`, Next.js (App Router) with TypeScript (strict mode) and
  Tailwind CSS.

**Dependencies beyond the user's stated stack** ✅ Approved in the plan review (constitution:
*Ask First* for new major dependencies):

| Dependency | Scope | Why |
|---|---|---|
| `springdoc-openapi-starter-webmvc-ui` | runtime | Generates the OpenAPI document. Required by constitution §V. |
| `org.testcontainers:postgresql` and `junit-jupiter` | test | Requested by the user. |
| `com.tngtech.archunit:archunit-junit5` | test | Automated architecture-boundary tests (constitution §III, architecture §11). |
| Vitest + React Testing Library | frontend test | Unit tests for the login form and API client. |
| Playwright | frontend test | End-to-end tests for the login and logout journey (constitution §VIII). |
| `server-only` | frontend runtime | Makes the Next.js build fail if a client component imports the server-only backend client. ✅ Approved in the Phase 6 review, 2026-12-08 (plan.md → Approval Record #17). |

**Alternatives**: Gradle instead of Maven. Either is acceptable; Maven was chosen for its
convention-based defaults. A reviewer may switch it without affecting the design.

## R13. Performance and scale targets

**Decision**: **No numeric targets are set for this feature.** The spec and
`docs/requirements.md` define none for authentication; NFR-006 covers only the product
listing. Setting one here would invent a requirement. The design stays efficient by
construction:
- Every lookup uses an index (`users.email`, `auth_sessions.token_hash`, and
  `login_attempts` on `(email, attempted_at)` and `(ip_address, attempted_at)`).
- BCrypt cost 12 dominates login latency at about 250 ms.

This is listed as an open item, to raise when NFR-007 load conditions are defined.

## R14. Observability and logging

**Decision**:
- Log each login outcome at `INFO` with these fields: outcome (`SUCCESS`, `FAILURE`,
  `RATE_LIMITED`), user id (only on success), client IP, and request id. The request id is
  a server-generated UUID that `RequestIdFilter` puts in the logging context (`MDC` key
  `requestId`) and returns as the `X-Request-Id` response header. Incoming values are
  ignored.
- **Never log** passwords, raw tokens, token hashes, or the supplied email on failure.
  Logging the email on failure would build a list of which emails were probed.
- This follows constitution §VII ("Logs contain no passwords, tokens, or secrets") and
  architecture §12. The spec defines no metrics, so none are added.
