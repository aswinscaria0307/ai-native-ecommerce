// POST /api/auth/login (plan.md → Request Flows → Frontend Route Handlers; research.md R3).
//
// 1. CSRF guard first. 2. Backend login on the server. 3. On success the token goes only into
// the __Host-session cookie; the browser gets the role and expiry. 4. Backend 401 and 429 become
// generic messages.
import { BackendUnavailableError, login } from "@/lib/api/backendClient";
import { problem, problemResponse } from "@/lib/api/problemDetails";
import { checkCsrf } from "@/lib/security/csrf";
import { sessionCookie } from "@/lib/security/sessionCookie";

export async function POST(request: Request): Promise<Response> {
  const rejection = checkCsrf(request);
  if (rejection) {
    return rejection;
  }

  const credentials = await readCredentials(request);
  if (!credentials) {
    return problemResponse(
      problem(400, "Bad Request", "The request body must be a JSON object with an email and a password."),
    );
  }

  let outcome;
  try {
    outcome = await login(credentials.email, credentials.password, {
      forwardedFor: request.headers.get("x-forwarded-for"),
    });
  } catch (error) {
    if (error instanceof BackendUnavailableError) {
      return problemResponse(problem(502, "Bad Gateway", "The service is temporarily unavailable. Please try again."));
    }
    throw error;
  }

  switch (outcome.kind) {
    case "success":
      return new Response(JSON.stringify({ role: outcome.role, expiresAt: outcome.expiresAt }), {
        status: 200,
        headers: {
          "Content-Type": "application/json",
          "Cache-Control": "no-store",
          "Set-Cookie": sessionCookie(outcome.token, outcome.expiresAt),
        },
      });
    case "invalid-credentials":
      return problemResponse(problem(401, "Unauthorized", "Invalid email or password."));
    case "rate-limited":
      return problemResponse(problem(429, "Too Many Requests", "Too many attempts. Please try again later."));
    case "invalid-request":
      return problemResponse(outcome.problem);
  }
}

/** The email and password, both strings, or `undefined` for any other body. */
async function readCredentials(request: Request): Promise<{ email: string; password: string } | undefined> {
  let body: unknown;
  try {
    body = await request.json();
  } catch {
    return undefined;
  }
  if (typeof body !== "object" || body === null || Array.isArray(body)) {
    return undefined;
  }
  const { email, password } = body as Record<string, unknown>;
  if (typeof email !== "string" || typeof password !== "string") {
    return undefined;
  }
  return { email, password };
}
