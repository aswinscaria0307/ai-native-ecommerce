// CSRF guard for every Route Handler that changes state (research.md R3; ADR-002).
//
// 1. Origin check: `Origin`, or the origin of `Referer` when `Origin` is missing, must equal
//    APP_ORIGIN exactly. This also blocks login CSRF, which SameSite cannot prevent because no
//    cookie exists yet.
// 2. Content type: only `application/json`. A cross-origin fetch with a JSON body needs a CORS
//    preflight, which the app never approves, and an HTML form cannot send JSON.
import { problem, problemResponse } from "@/lib/api/problemDetails";

/**
 * Returns `null` when the request may proceed, otherwise the `403` or `415` Problem Details
 * response to send. Call it before doing anything else in the handler.
 *
 * @throws Error when APP_ORIGIN is not configured, so a misconfiguration fails closed.
 */
export function checkCsrf(request: Request): Response | null {
  const appOrigin = process.env.APP_ORIGIN;
  if (!appOrigin) {
    throw new Error("APP_ORIGIN is not configured; refusing state-changing requests.");
  }

  if (requestOrigin(request) !== appOrigin) {
    return problemResponse(problem(403, "Forbidden", "The request origin is not allowed."));
  }

  if (!isJson(request.headers.get("content-type"))) {
    return problemResponse(
      problem(415, "Unsupported Media Type", "The request body must be sent as application/json."),
    );
  }

  return null;
}

/** The `Origin` header, or else the origin of `Referer`; `undefined` when neither is usable. */
function requestOrigin(request: Request): string | undefined {
  const origin = request.headers.get("origin");
  if (origin !== null) {
    return origin;
  }
  const referer = request.headers.get("referer");
  if (referer === null || !URL.canParse(referer)) {
    return undefined;
  }
  return new URL(referer).origin;
}

/** `application/json`, optionally with parameters such as `charset`. */
function isJson(contentType: string | null): boolean {
  if (contentType === null) {
    return false;
  }
  return contentType.split(";", 1)[0].trim().toLowerCase() === "application/json";
}
