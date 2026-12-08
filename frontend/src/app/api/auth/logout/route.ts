// POST /api/auth/logout (plan.md → Request Flows → Frontend Route Handlers; research.md R3).
//
// 1. CSRF guard first; a rejected request keeps its cookie, so other sites cannot log users out.
// 2. Revoke the session in the backend with the cookie's token as a Bearer token.
// 3. Always clear the cookie, even when the backend returns 401 or cannot be reached.
import { BackendUnavailableError, logout } from "@/lib/api/backendClient";
import { problem, problemResponse } from "@/lib/api/problemDetails";
import { checkCsrf } from "@/lib/security/csrf";
import { clearSessionCookie, readSessionToken } from "@/lib/security/sessionCookie";

export async function POST(request: Request): Promise<Response> {
  const rejection = checkCsrf(request);
  if (rejection) {
    return rejection;
  }

  const clearCookie = { "Set-Cookie": clearSessionCookie() };
  const token = readSessionToken(request.headers.get("cookie"));

  if (token !== undefined) {
    try {
      // "unauthorized" means the session had already ended; the cookie is cleared either way.
      await logout(token, { forwardedFor: request.headers.get("x-forwarded-for") });
    } catch (error) {
      if (error instanceof BackendUnavailableError) {
        return problemResponse(
          problem(502, "Bad Gateway", "You were logged out on this device, but the session could not be ended on the server."),
          clearCookie,
        );
      }
      throw error;
    }
  }

  return new Response(null, { status: 204, headers: { ...clearCookie, "Cache-Control": "no-store" } });
}
