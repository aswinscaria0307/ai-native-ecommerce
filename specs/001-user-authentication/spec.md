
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
- Q: How should the system defend against repeated failed login attempts? → A: Rate-limit per email and per IP address (5 failures per 15 minutes); excess attempts get a generic "too many attempts" error; no account lockout or account state change.
- Q: What error does a disabled account see when the correct password is entered? → A: A specific "account disabled, contact support" message only when the password is correct; otherwise the generic authentication error.
  - The password MUST be verified before account status is checked. The disabled-account
    message is returned only after a successful password check.
  - Login attempts for unregistered emails MUST take a similar time as attempts for
    registered emails (e.g., run a dummy hash comparison), so response timing does not
    reveal whether an email is registered.
  - Failed-attempt rate limiting (FR-006) applies to all login attempts, including attempts
    on disabled accounts.
  - The disabled-account message MUST NOT state the reason the account was disabled.
  - Known trade-off: the disabled-account response confirms that the credentials are valid.
    If accounts are later disabled for security or fraud reasons, those cases MUST return
    the generic authentication error instead.
- Q: Should this login feature also serve administrators, or only customers? → A: One login for all users; each account has a role (customer or admin), and the issued token identifies the role.
- Q: When a user logs out, should only the current session end, or all sessions? → A: Current session only; its token is immediately rejected by the server afterwards.

## 3. Target Users

- Registered customers
- Existing account holders
- Administrators (same login as customers, distinguished by role)

## 4. Functional Requirements

### FR-001: User Login
The system shall allow registered users (customers and
administrators) to authenticate using their email and
password.

### FR-002: Invalid Credentials
The system shall reject invalid login credentials
and return a generic authentication error.

### FR-003: Disabled Accounts
The system shall prevent disabled accounts
from successfully authenticating. When the correct
password is supplied for a disabled account, the system
shall return a specific "account disabled, contact
support" error. When an incorrect password is supplied
for a disabled account, the system shall return the same
generic authentication error as FR-002.

- The system shall verify the password before checking
  account status. The disabled-account error shall be
  returned only after a successful password check.
- The disabled-account error shall not state the reason
  the account was disabled.
- Accounts disabled for security or fraud reasons shall
  receive the generic authentication error (FR-002), not
  the disabled-account error.

Known trade-off: the disabled-account error confirms
that the supplied credentials are valid. This is accepted
for ordinary disabled accounts; the security/fraud
exception above limits the exposure.

### FR-004: Authentication Token
The system shall issue a valid authentication
token after successful authentication. The token
shall identify the authenticated user's role.

### FR-005: Logout
The system shall allow authenticated users
to terminate their current session. After logout, the
server shall immediately reject the token of that
session. Other sessions of the same user shall remain
active.

### FR-006: Login Rate Limiting
The system shall limit failed login attempts to 5 per
15 minutes per email address and 5 per 15 minutes per
IP address. Attempts beyond the limit shall be rejected
with a generic "too many attempts" error, without
locking the account or changing its state. The limit
shall apply identically to registered and unregistered
email addresses (see NFR-003). The limit shall apply to
all login attempts, including attempts on disabled
accounts; a disabled-account attempt counts as a failed
attempt even when the password is correct.

### FR-007: User Roles
Each account shall have exactly one role: customer or
admin. Customers and administrators shall authenticate
through the same login mechanism (FR-001).

## 5. Non-Functional Requirements

### NFR-001: Password Security
The system shall never store passwords in plain text.

### NFR-002: Transport Security
Authentication traffic shall be protected
using HTTPS in production.

### NFR-003: Privacy
Authentication errors shall not reveal
whether an email address is registered. The only
exception is the disabled-account error in FR-003, which
is returned only when the correct password is supplied.
Login attempts for unregistered emails shall take a
similar time as attempts for registered emails (e.g., by
running a dummy hash comparison), so response timing does
not reveal whether an email address is registered.

## 6. Acceptance Criteria

- Valid credentials result in successful login.
- Invalid credentials are rejected.
- Disabled accounts cannot log in.
- A disabled account with the correct password receives the
  "account disabled, contact support" error; with an incorrect
  password it receives the generic authentication error.
- Account status is checked only after the password is
  verified; the disabled-account error is never returned for
  an incorrect password.
- The disabled-account error does not include the reason the
  account was disabled.
- An account disabled for security or fraud reasons receives
  the generic authentication error, even with the correct
  password.
- Attempts on disabled accounts count toward the rate limit,
  including attempts with the correct password.
- Login attempts with unregistered emails take a similar time
  to attempts with registered emails, so timing does not
  reveal whether an email is registered.
- Successful login returns an authentication token.
- The token issued to a customer identifies the customer role;
  the token issued to an administrator identifies the admin role.
- After logout, the logged-out session's token is rejected by
  the server; the user's other sessions remain valid.
- After 5 failed attempts within 15 minutes for the same email
  or IP address, further attempts are rejected with a generic
  "too many attempts" error, and the account is not locked.
- Rate-limit responses are identical for registered and
  unregistered email addresses.

## 7. Out of Scope

- Google authentication
- Facebook authentication
- Multi-factor authentication
- Social login
- User registration (account creation); covered by a separate feature specification

## 8. Assumptions Requiring Confirmation

- Email is the unique account identifier.
- The authentication token type and lifetime
  must be agreed during technical planning.
- Password reset is outside this feature's scope.
