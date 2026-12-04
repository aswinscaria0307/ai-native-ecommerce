# ADR-002: Authentication token strategy

## Status
Accepted (plan review for `001-user-authentication`, 2026-12-04)

## Context

`docs/architecture.md` §14 lists the authentication token strategy and
lifecycle as a decision that needs an Architecture Decision Record.

The user authentication feature
(`specs/001-user-authentication/spec.md`) requires:

- the system to determine the user's role from a valid
  token (FR-004);
- immediate server-side rejection of a logged-out
  token, while the user's other sessions stay valid
  (FR-005);
- rejection of tokens issued to accounts that are
  later disabled (FR-003).

All three need a server-side check on every request,
whatever the token format.

## Decision

1. **Token type**: opaque random bearer token.
   - 32 bytes from a cryptographically secure random
     generator, returned to the client once, encoded
     as base64url.
   - The client sends it as
     `Authorization: Bearer <token>`.
2. **Storage**: only the SHA-256 hash of the token is
   stored, in a server-side session record
   (`auth_sessions`) linked to the user. Raw tokens are
   never stored or logged.
3. **Validation**: on each request the backend hashes
   the presented token and accepts it only when all of
   these hold:
   - a session with that hash exists;
   - the session is not revoked;
   - the session has not expired;
   - the user's status is active.

   The user's role comes from this lookup. The login
   response also returns the role.
4. **Lifetime**: 8 hours from issue (absolute), with no
   refresh. The lifetime is configurable through an
   environment variable.
5. **Logout**: revokes only the presented token's
   session.
6. **Browser handling**: the Next.js frontend keeps the
   token in a cookie set by its server-side Route
   Handlers. The cookie is `HttpOnly`, `Secure`,
   `SameSite=Strict` and named with the `__Host-` prefix,
   so browser JavaScript never sees the token. Route
   Handlers that change state also check the request's
   `Origin` header to block CSRF. The backend itself
   uses only Bearer headers and sets no cookies.

## Reasons

- Revocation and the disabled-account check already need
  a database lookup on every request. A self-contained
  token (JWT) would add signing-key management and give
  no statelessness benefit.
- Opaque tokens carry no readable claims, so a leaked
  token reveals nothing about the user.
- Storing only hashes means a database leak gives no
  usable tokens.
- An `HttpOnly` cookie can't be read by scripts injected
  through XSS.

## Alternatives Considered

- **JWT with a role claim and a `jti` denylist**:
  rejected. It still needs a lookup on every request,
  and adds key rotation and algorithm choice.
- **Server-side HTTP session (`JSESSIONID`) set by the
  backend**: rejected. It ties the REST API to cookies
  and needs backend CSRF protection.
- **Access token plus refresh token**: rejected. The
  spec has no refresh requirement.
- **Token in browser `localStorage`**: rejected because
  XSS can steal it.

## Consequences

- Every authenticated request runs one indexed lookup in
  PostgreSQL.
- Expired and revoked session rows build up until a
  cleanup policy is defined.
- If APIs are later called directly by third parties,
  they can use the same Bearer scheme. Moving to
  self-contained tokens would need a new ADR.
- FR-004 was amended to "The system shall determine the
  authenticated user's role from a valid token."
