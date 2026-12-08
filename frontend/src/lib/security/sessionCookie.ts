// The __Host-session cookie that holds the backend token in the browser (research.md R3 →
// Session cookie attributes; data-model.md → LoginResponse.expiresAt).
//
// The `__Host-` prefix makes the browser require Secure, Path=/ and no Domain. HttpOnly keeps
// the token away from scripts, SameSite=Strict keeps it off cross-site requests, and Max-Age
// never outlives the token.

export const SESSION_COOKIE_NAME = "__Host-session";

const ATTRIBUTES = "HttpOnly; Secure; SameSite=Strict; Path=/";

// Backend tokens are base64url. Anything else could inject cookie attributes.
const TOKEN_PATTERN = /^[A-Za-z0-9_-]+$/;

/** The Set-Cookie value that stores `token` until `expiresAt` (an ISO-8601 instant). */
export function sessionCookie(token: string, expiresAt: string, now: Date = new Date()): string {
  if (!TOKEN_PATTERN.test(token)) {
    throw new Error("The session token is not a base64url string.");
  }
  const expiry = Date.parse(expiresAt);
  if (Number.isNaN(expiry)) {
    throw new Error("expiresAt is not a valid date.");
  }
  // Rounded down, so the cookie never outlives the token.
  const maxAge = Math.max(0, Math.floor((expiry - now.getTime()) / 1000));
  return `${SESSION_COOKIE_NAME}=${token}; ${ATTRIBUTES}; Max-Age=${maxAge}`;
}

/** The Set-Cookie value that deletes the cookie: the same attributes with Max-Age=0. */
export function clearSessionCookie(): string {
  return `${SESSION_COOKIE_NAME}=; ${ATTRIBUTES}; Max-Age=0`;
}

/** The session token from a `Cookie` request header, or `undefined` when there is none. */
export function readSessionToken(cookieHeader: string | null): string | undefined {
  if (cookieHeader === null) {
    return undefined;
  }
  for (const pair of cookieHeader.split(";")) {
    const separator = pair.indexOf("=");
    if (separator !== -1 && pair.slice(0, separator).trim() === SESSION_COOKIE_NAME) {
      const value = pair.slice(separator + 1).trim();
      return value === "" ? undefined : value;
    }
  }
  return undefined;
}
