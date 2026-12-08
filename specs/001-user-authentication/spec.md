
# Feature Specification: User Authentication

## 1. Objective

Allow registered customers to securely access their
e-commerce accounts.

## 2. North Star

Provide a secure, reliable and user-friendly
authentication experience.

## Clarifications

### Session 2026-12-04

- Q: Is customer self-registration part of this feature, or a separate feature? → A: Separate feature; registration is out of scope here.
- Q: How should the system defend against repeated failed login attempts? → A: Rate-limit per email and per IP address (5 failures per 15 minutes); excess attempts get a generic "too many attempts" error; no account lockout or account state change. *(Per-email scope amended by the plan review below: the limit applies per email + IP combination.)*
- Q: What error does a disabled account see when the correct password is entered? → A: *(Original answer superseded; see "Superseded answers" below.)* Current answer: the same generic authentication error as any other failure (see the account-status answer below). Still in force from the original answer:
  - Login attempts for unregistered emails MUST take a similar time as attempts for
    registered emails (e.g., run a dummy hash comparison), so response timing does not
    reveal whether an email is registered.
  - Failed-attempt rate limiting (FR-006) applies to all login attempts, including attempts
    on disabled accounts.
- Q: Should this login feature also serve administrators, or only customers? → A: One login for all users; each account has a role (customer or admin), and the issued token identifies the role. *(Amended by the plan review below: the system determines the role from a valid token.)*
- Q: When a user logs out, should only the current session end, or all sessions? → A: Current session only; its token is immediately rejected by the server afterwards.
- Q: Is the email address the unique account identifier, and is it matched regardless of case? → A: Yes; email is the unique identifier, matched case-insensitively, with leading/trailing spaces ignored.
- Q: How should the system tell an ordinary disabled account apart from one disabled for security or fraud reasons? → A: It does not need to: account status is active or disabled, and every disabled account gets the generic authentication error (the specific disabled-account message is dropped).

#### Plan review decisions (2026-12-04)

- Q: What kind of token is issued, and how is the role conveyed? → A: An opaque token, stored only as a hash on the server; the system determines the user's role from a valid token (FR-004 amended; see `docs/adr/ADR-002-authentication-token-strategy.md`).
- Q: How long is a token valid? → A: 8 hours from login (absolute lifetime); there is no refresh.
- Q: What happens to tokens already issued when an account is disabled? → A: The server rejects them from the moment the account is disabled (FR-003 amended).
- Q: How is the per-email rate limit scoped, and is it ever reset? → A: It applies per email + IP combination, so attempts from other IP addresses cannot block a victim's email. A successful login resets the failure count for that email + IP combination. The per-IP failure count is never reset by a successful login.
- Q: Are unregistered emails rate-limited the same way as registered ones? → A: Yes; failures on unregistered emails are counted and limited identically (NFR-003).
- Q: Which client IP address is used for rate limiting? → A: The connection's address; a forwarded client address (`X-Forwarded-For`) is used only when the request comes from a configured trusted proxy.
- Q: How long are failed-attempt records kept? → A: Records older than 24 hours are deleted.

#### Phase 3 review decisions (2026-12-06)

- Q: What happens to a password longer than 72 bytes (UTF-8)? → A: It can never authenticate; the attempt gets the generic invalid-credentials failure (FR-001, FR-002). Feature 002 (User Registration) must reject such passwords when an account is created (§7, *Constraints on feature 002*).

#### Phase 6 review decisions (2026-12-08)

- Q: What happens when a browser user logs out while the server cannot be reached? → A: The browser's session cookie is still cleared, so the user is logged out on that device. The server session itself is not ended: its token stays valid until it expires (at most 8 hours after login, FR-004) (FR-005).

#### Superseded answers (history)

- Original answer to "What error does a disabled account see when the correct password is entered?": a specific "account disabled, contact support" message only when the password is correct, otherwise the generic authentication error. Its sub-rules were dropped with it: the password was verified before the account status; the message never stated the reason; and the known trade-off was that the message confirmed the credentials were valid, with accounts disabled for security or fraud getting the generic error instead.

## 3. Target Users

- Registered customers
- Existing account holders
- Administrators (same login as customers, distinguished by role)

## User Stories

These user stories group the functional requirements in §4 for delivery. They add no
requirements of their own; the FRs, NFRs and acceptance criteria remain the source of truth.

| Story | Priority | Requirements covered |
|---|---|---|
| US1 — Log in with email and password | P1 (MVP) | FR-001, FR-002, FR-003 (login), FR-004 (token issue and lifetime), FR-007, NFR-001, NFR-003 (errors and timing) |
| US2 — Use a token, and log out | P1 | FR-003 (existing tokens), FR-004 (role from token, expiry), FR-005 |
| US3 — Login rate limiting | P2 | FR-006, NFR-003 (identical limiting, 24-hour retention) |
| US4 — Browser login and logout | P3 | FR-001 and FR-005 through the web interface |

### US1 — Log in with email and password (P1, MVP)
As a registered customer or administrator, I want to log in with my email and password so
that I can access my account.

**Independent test**: valid, invalid, unregistered-email and disabled-account login attempts
behave as described in §6, without any other story in place.

### US2 — Use a token, and log out (P1)
As a logged-in user, I want my token to be accepted until I log out, it expires, or my
account is disabled, so that my session is secure and ends when I choose.

**Independent test**: tokens are accepted or rejected as described in §6 (logout, expiry,
disabled accounts, role from token), using sessions created directly for the test.

### US3 — Login rate limiting (P2)
As the platform operator, I want repeated failed logins to be limited, so that passwords
can't be guessed at scale and a victim can't be locked out by someone else.

**Independent test**: the rate-limit, reset, trusted-proxy and retention criteria in §6.

### US4 — Browser login and logout (P3)
As a customer or administrator using a browser, I want a login page and a logout action,
so that I can sign in and out without using the API directly.

**Independent test**: a user logs in through the login page, sees the signed-in state, logs
out, and the old session's token is then rejected by the server.

## 4. Functional Requirements

### FR-001: User Login
The system shall allow registered users (customers and
administrators) to authenticate using their email and
password.

- Email is the unique account identifier.
- Email matching shall be case-insensitive and shall
  ignore leading and trailing spaces. No two accounts may
  have emails that differ only by case or surrounding
  spaces.
- The email + IP rate limit (FR-006) shall use the same
  matching, so differently cased forms of one email count
  as one address.
- A password longer than 72 bytes (UTF-8) can never
  authenticate, because BCrypt uses only the first 72 bytes.
  Such an attempt gets the same generic failure as any other
  invalid credentials (FR-002) and costs the same work
  (NFR-003). See *Constraints on feature 002* in §7.

### FR-002: Invalid Credentials
The system shall reject invalid login credentials
and return a generic authentication error.

### FR-003: Disabled Accounts
Each account shall have a status of either active or
disabled. The system shall prevent disabled accounts
from successfully authenticating. Login attempts on a
disabled account shall receive the same generic
authentication error as FR-002, whether or not the
supplied password is correct.

- Tokens issued before an account was disabled shall be
  rejected by the server once the account is disabled.

### FR-004: Authentication Token
The system shall issue a valid authentication
token after successful authentication. The system
shall determine the authenticated user's role from a
valid token.

- A token shall be valid for 8 hours from issue
  (absolute lifetime). There is no token refresh; after
  expiry the user must log in again.

### FR-005: Logout
The system shall allow authenticated users
to terminate their current session. After logout, the
server shall immediately reject the token of that
session. Other sessions of the same user shall remain
active.

In the browser (US4), logging out always clears the session
cookie. If the server cannot be reached during logout, the
cookie is still cleared, but the server session is not ended
and its token remains valid until it expires (FR-004)
(Phase 6 review, 2026-12-08).

### FR-006: Login Rate Limiting
The system shall limit failed login attempts to 5 per
15 minutes per email address and IP address combination,
and 5 per 15 minutes per IP address. Attempts beyond
either limit shall be rejected with a generic "too many
attempts" error, without locking the account or
changing its state.

- The email + IP limit applies to each email + IP address
  combination, so failures from other IP addresses do
  not block the email.
- A successful login resets the failure count for that
  email + IP address combination. A successful login
  never resets the per-IP failure count.
- The limits shall apply identically to registered and
  unregistered email addresses (see NFR-003): failures on
  unregistered emails are counted and limited the same
  way.
- The limits shall apply to all login attempts, including
  attempts on disabled accounts; a disabled-account
  attempt counts as a failed attempt even when the
  password is correct.
- The client IP address shall be the connection's
  address. A forwarded client address (e.g.,
  `X-Forwarded-For`) shall be used only when the request
  comes from a configured trusted proxy.

### FR-007: User Roles
Each account shall have exactly one role: customer or
admin. Customers and administrators shall authenticate
through the same login mechanism (FR-001).

## 5. Non-Functional Requirements

### NFR-001: Password Security
The system shall never store passwords in plain text.

- Verification: this feature only reads password hashes; it never writes them, because
  accounts are created by registration. NFR-001 is verified by feature 002 (User
  Registration).

### NFR-002: Transport Security
Authentication traffic shall be protected
using HTTPS in production.

### NFR-003: Privacy
Authentication errors shall not reveal
whether an email address is registered, or whether an
account is disabled. Response timing shall not reveal
whether an email address is registered either. This is
met and verified by the §6 acceptance criterion that every
login path performs exactly one BCrypt verification and
every failed path returns an identical 401 body.

- Records of failed login attempts shall be deleted
  once they are older than 24 hours.

## 6. Acceptance Criteria

- Valid credentials result in successful login.
- Invalid credentials are rejected.
- Disabled accounts cannot log in.
- A disabled account receives the same generic authentication
  error as invalid credentials, with either a correct or an
  incorrect password.
- A token issued before an account is disabled is rejected
  by the server after the account is disabled.
- Attempts on disabled accounts count toward the rate limit,
  including attempts with the correct password.
- Every login path performs exactly one BCrypt verification
  (against a dummy hash when the email is unregistered), and
  every failed path returns an identical 401 body. This
  covers every attempt that reaches the credential check,
  not those rejected earlier by validation or the rate limit.
- Login succeeds when the email is entered with different
  capitalization or surrounding spaces (e.g., " Jane@Shop.com "
  for an account registered as "jane@shop.com").
- Failed attempts using differently cased forms of one email
  from the same IP address count toward the same email + IP
  rate limit.
- Successful login returns an authentication token.
- The system determines the customer role from a token
  issued to a customer, and the admin role from a token
  issued to an administrator.
- A token is rejected once 8 hours have passed since it
  was issued.
- After logout, the logged-out session's token is rejected by
  the server; the user's other sessions remain valid.
- After 5 failed attempts within 15 minutes for the same
  email from the same IP address, or for the same IP
  address, further attempts are rejected with a generic
  "too many attempts" error, and the account is not locked.
- Failed attempts on an email from one IP address do not
  block login attempts on that email from another IP address.
- A successful login resets the failure count for that
  email + IP combination but not the per-IP failure count.
- Rate-limit responses are identical for registered and
  unregistered email addresses.
- `X-Forwarded-For` is ignored unless the request comes from
  a configured trusted proxy.
- Failed-attempt records older than 24 hours are deleted.

## 7. Out of Scope

- Google authentication
- Facebook authentication
- Multi-factor authentication
- Social login
- User registration (account creation); covered by a separate feature specification

### Constraints on feature 002 (User Registration)

Recorded in the Phase 3 review (2026-12-06). Feature 002's specification must include:

- **72-byte password limit**: registration shall reject any password longer than
  72 bytes (UTF-8), with a validation error. Login treats such passwords as
  invalid credentials (FR-001), so an account created with one could never log in.
  The limit is in bytes, not characters: 37 two-byte characters already exceed it.
- Password reset

## 8. Assumptions Requiring Confirmation

- None at present.
